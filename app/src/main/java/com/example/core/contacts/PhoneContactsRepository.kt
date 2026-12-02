package com.example.core.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.example.core.performance.BoundedMemoryCache
import com.example.core.performance.DevicePerformanceMonitor
import com.example.core.performance.PerformanceTier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

@Immutable
data class PhoneNumberOption(
    val displayNumber: String,
    val normalizedNumber: String,
    val typeLabel: String,
    val isPrimary: Boolean
)

@Immutable
data class DeviceContactItem(
    val contactId: String,
    val lookupKey: String,
    val displayName: String,
    val phoneNumbers: List<PhoneNumberOption>,
    val primaryPhone: PhoneNumberOption?,
    val thumbnailUri: String?
)

@Immutable
data class SelectedContactDetails(
    val contactId: String,
    val lookupKey: String,
    val displayName: String,
    val selectedPhone: PhoneNumberOption?,
    val email: String?
)

@Immutable
data class ContactPageResult(
    val items: List<DeviceContactItem>,
    val totalMatchingContacts: Int,
    val hasMore: Boolean,
    val isStaleWarning: Boolean = false
)

/**
 * Pure JVM helper for deduplicating & ordering per-contact phone entries.
 */
object ContactProjectionHelper {

    fun deduplicatePhones(candidates: List<PhoneNumberOption>): List<PhoneNumberOption> {
        if (candidates.isEmpty()) return emptyList()
        val seenKeys = LinkedHashMap<String, PhoneNumberOption>(candidates.size)
        for (option in candidates) {
            val trimmed = option.displayNumber.trim()
            if (trimmed.isEmpty()) continue
            val norm = PhoneNumberNormalizer.normalize(trimmed)
            val key = if (norm.isValid && norm.normalizedKey.isNotEmpty()) {
                norm.normalizedKey
            } else {
                trimmed.filterNot { it.isWhitespace() }
            }
            val cleaned = option.copy(
                displayNumber = trimmed,
                normalizedNumber = if (norm.isValid) norm.normalizedKey else ""
            )
            val existing = seenKeys[key]
            if (existing == null || (!existing.isPrimary && cleaned.isPrimary)) {
                seenKeys[key] = cleaned
            }
        }
        return seenKeys.values.sortedWith(
            compareByDescending<PhoneNumberOption> { it.isPrimary }
                .thenBy { it.typeLabel }
                .thenBy { it.displayNumber }
        )
    }
}

/**
 * Native Android Contacts Provider repository backed exclusively by `ContactsContract` & `ContentResolver`.
 * - Zero hardcoded/dummy contacts.
 * - All ContentResolver queries execute on `Dispatchers.IO`.
 * - Batched projections + immediate cursor `.use {}` closing + LRU cache scaled to device RAM.
 * - Zero PII logging.
 */
class PhoneContactsRepository(
    context: Context,
    private val performanceMonitor: DevicePerformanceMonitor
) {
    private val appContext = context.applicationContext
    private val contentResolver = appContext.contentResolver

    private val pageCache = BoundedMemoryCache<String, ContactPageResult>(
        maxEntries = performanceMonitor.config.value.cacheMaxEntries.coerceAtLeast(16)
    )
    private val thumbnailCache = BoundedMemoryCache<String, ImageBitmap>(
        maxEntries = performanceMonitor.config.value.cacheMaxEntries.coerceAtLeast(16)
    )

    fun hasReadContactsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun clearTransientCaches() {
        pageCache.clear()
        thumbnailCache.clear()
    }

    fun observeContactsChanges(): Flow<Unit> = callbackFlow {
        if (!hasReadContactsPermission()) {
            close()
            return@callbackFlow
        }
        val handler = Handler(Looper.getMainLooper())
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                pageCache.clear()
                trySend(Unit)
            }
        }
        runCatching {
            contentResolver.registerContentObserver(
                ContactsContract.Contacts.CONTENT_URI,
                true,
                observer
            )
        }
        awaitClose {
            runCatching { contentResolver.unregisterContentObserver(observer) }
        }
    }

    suspend fun loadContactsPage(
        query: String,
        offset: Int = 0,
        limit: Int = performanceMonitor.config.value.listPageSize.coerceIn(25, 100),
        forceRefresh: Boolean = false
    ): Result<ContactPageResult> = withContext(Dispatchers.IO) {
        if (!hasReadContactsPermission()) {
            return@withContext Result.failure(SecurityException("Contacts permission is not granted."))
        }
        val perfConfig = performanceMonitor.config.value
        pageCache.resize(perfConfig.cacheMaxEntries)

        val cleanQuery = query.trim()
        val cacheKey = "${cleanQuery.lowercase()}|$offset|$limit"
        if (!forceRefresh) {
            pageCache.get(cacheKey)?.let { cached ->
                return@withContext Result.success(cached)
            }
        }

        try {
            val matchingPhoneContactIds: Set<String> = if (cleanQuery.isNotEmpty() && cleanQuery.any { it.isDigit() || it == '+' }) {
                queryContactIdsMatchingPhone(cleanQuery)
            } else {
                emptySet()
            }

            coroutineContext.ensureActive()

            data class ContactStub(
                val id: String,
                val lookupKey: String,
                val name: String,
                val thumbUri: String?
            )

            val contactProjection = arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ContactsContract.Contacts.PHOTO_THUMBNAIL_URI
            )

            val allMatches = ArrayList<ContactStub>()
            val selection: String?
            val selectionArgs: Array<String>?
            if (cleanQuery.isEmpty()) {
                selection = null
                selectionArgs = null
            } else {
                val pattern = "%$cleanQuery%"
                if (matchingPhoneContactIds.isEmpty()) {
                    selection = "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} LIKE ?"
                    selectionArgs = arrayOf(pattern)
                } else {
                    // Build safe placeholder list in chunks if needed; query all IDs if matchingPhoneContactIds <= 300
                    val idSubset = matchingPhoneContactIds.take(300)
                    val placeholders = idSubset.joinToString(",") { "?" }
                    selection = "(${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} LIKE ? OR ${ContactsContract.Contacts._ID} IN ($placeholders))"
                    selectionArgs = arrayOf(pattern, *idSubset.toTypedArray())
                }
            }

            contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                contactProjection,
                selection,
                selectionArgs,
                "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID)
                val lookupIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.LOOKUP_KEY)
                val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                val thumbIdx = cursor.getColumnIndex(ContactsContract.Contacts.PHOTO_THUMBNAIL_URI)

                while (cursor.moveToNext()) {
                    coroutineContext.ensureActive()
                    val cId = cursor.getString(idIdx) ?: continue
                    val lookup = cursor.getString(lookupIdx) ?: cId
                    val name = cursor.getString(nameIdx)?.trim().orEmpty().ifEmpty { "Unnamed contact" }
                    val thumb = if (thumbIdx >= 0 && perfConfig.tier != PerformanceTier.LOW_RAM) {
                        cursor.getString(thumbIdx)
                    } else {
                        null
                    }
                    allMatches.add(ContactStub(cId, lookup, name, thumb))
                }
            }

            val totalCount = allMatches.size
            val safeOffset = offset.coerceIn(0, totalCount)
            val endIndex = (safeOffset + limit).coerceAtMost(totalCount)
            val pageStubs = allMatches.subList(safeOffset, endIndex)
            val hasMore = endIndex < totalCount

            val phonesByContactId = if (pageStubs.isNotEmpty()) {
                batchFetchPhones(pageStubs.map { it.id })
            } else {
                emptyMap()
            }

            val items = pageStubs.map { stub ->
                val dedupedPhones = ContactProjectionHelper.deduplicatePhones(
                    phonesByContactId[stub.id].orEmpty()
                )
                DeviceContactItem(
                    contactId = stub.id,
                    lookupKey = stub.lookupKey,
                    displayName = stub.name,
                    phoneNumbers = dedupedPhones,
                    primaryPhone = dedupedPhones.firstOrNull(),
                    thumbnailUri = stub.thumbUri
                )
            }

            val page = ContactPageResult(
                items = items,
                totalMatchingContacts = totalCount,
                hasMore = hasMore
            )
            pageCache.put(cacheKey, page)
            Result.success(page)
        } catch (ce: CancellationException) {
            throw ce
        } catch (sec: SecurityException) {
            Result.failure(sec)
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Could not load phone contacts: ${e.message ?: "Provider error"}"))
        }
    }

    /**
     * Lazy detail lookup on selection: verifies contact existence & retrieves email on demand.
     * Gracefully returns null if the contact was deleted from the device in the meantime.
     */
    suspend fun fetchContactDetails(
        contact: DeviceContactItem,
        chosenPhone: PhoneNumberOption?
    ): Result<SelectedContactDetails?> = withContext(Dispatchers.IO) {
        if (!hasReadContactsPermission()) {
            return@withContext Result.failure(SecurityException("Contacts permission is not granted."))
        }
        try {
            val latestStub = querySingleContactHeader(contact.contactId)
                ?: return@withContext Result.success(null)
            val email = queryPrimaryEmail(contact.contactId)
            val finalPhone = chosenPhone ?: contact.primaryPhone
            Result.success(
                SelectedContactDetails(
                    contactId = latestStub.first,
                    lookupKey = latestStub.second,
                    displayName = latestStub.third,
                    selectedPhone = finalPhone,
                    email = email
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Refreshes an already-linked saved customer against the live device Contacts Provider.
     * Returns null cleanly if the contact was deleted from the phone or permission is absent.
     */
    suspend fun fetchLatestSourceContact(
        contactId: String,
        lookupKey: String?
    ): SelectedContactDetails? = withContext(Dispatchers.IO) {
        if (!hasReadContactsPermission() || contactId.isBlank()) return@withContext null
        runCatching {
            val resolvedId = resolveContactId(contactId, lookupKey) ?: return@withContext null
            val header = querySingleContactHeader(resolvedId) ?: return@withContext null
            val phones = ContactProjectionHelper.deduplicatePhones(
                batchFetchPhones(listOf(resolvedId))[resolvedId].orEmpty()
            )
            val email = queryPrimaryEmail(resolvedId)
            SelectedContactDetails(
                contactId = header.first,
                lookupKey = header.second,
                displayName = header.third,
                selectedPhone = phones.firstOrNull(),
                email = email
            )
        }.getOrNull()
    }

    suspend fun loadThumbnailBitmap(uriString: String?): ImageBitmap? {
        if (uriString.isNullOrBlank()) return null
        if (performanceMonitor.config.value.tier == PerformanceTier.LOW_RAM) return null
        thumbnailCache.get(uriString)?.let { return it }

        return withContext(Dispatchers.IO) {
            runCatching {
                contentResolver.openInputStream(uriString.toUri())?.use { stream ->
                    BitmapFactory.decodeStream(stream)?.asImageBitmap()
                }
            }.getOrNull()?.also { bmp ->
                thumbnailCache.put(uriString, bmp)
            }
        }
    }

    private fun queryContactIdsMatchingPhone(query: String): Set<String> {
        val result = HashSet<String>()
        val filterUri = Uri.withAppendedPath(
            ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI,
            Uri.encode(query)
        )
        runCatching {
            contentResolver.query(
                filterUri,
                arrayOf(ContactsContract.CommonDataKinds.Phone.CONTACT_ID),
                null,
                null,
                null
            )?.use { cursor ->
                val idx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                if (idx >= 0) {
                    while (cursor.moveToNext()) {
                        cursor.getString(idx)?.let { result.add(it) }
                    }
                }
            }
        }
        return result
    }

    private fun batchFetchPhones(contactIds: List<String>): Map<String, List<PhoneNumberOption>> {
        val map = HashMap<String, MutableList<PhoneNumberOption>>(contactIds.size)
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.LABEL,
            ContactsContract.CommonDataKinds.Phone.IS_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY
        )
        val resources = appContext.resources
        contactIds.chunked(200).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} IN ($placeholders)",
                chunk.toTypedArray(),
                null
            )?.use { cursor ->
                val cidIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val typeIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.TYPE)
                val labelIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)
                val priIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.IS_PRIMARY)
                val supIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY)

                while (cursor.moveToNext()) {
                    val cid = cursor.getString(cidIdx) ?: continue
                    val rawNum = cursor.getString(numIdx)?.trim().orEmpty()
                    if (rawNum.isEmpty()) continue
                    val typeInt = cursor.getInt(typeIdx)
                    val customLabel = if (labelIdx >= 0) cursor.getString(labelIdx) else null
                    val typeLabel = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                        resources,
                        typeInt,
                        customLabel
                    ).toString().ifBlank { "Other" }
                    val isPri = (priIdx >= 0 && cursor.getInt(priIdx) != 0) ||
                        (supIdx >= 0 && cursor.getInt(supIdx) != 0)

                    val list = map.getOrPut(cid) { mutableListOf() }
                    list.add(
                        PhoneNumberOption(
                            displayNumber = rawNum,
                            normalizedNumber = PhoneNumberNormalizer.normalizedKeyOrEmpty(rawNum),
                            typeLabel = typeLabel,
                            isPrimary = isPri
                        )
                    )
                }
            }
        }
        return map
    }

    private fun querySingleContactHeader(contactId: String): Triple<String, String, String>? {
        val projection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY
        )
        contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            projection,
            "${ContactsContract.Contacts._ID} = ?",
            arrayOf(contactId),
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getString(0) ?: return null
                val lookup = cursor.getString(1) ?: id
                val name = cursor.getString(2)?.trim().orEmpty().ifEmpty { "Unnamed contact" }
                return Triple(id, lookup, name)
            }
        }
        return null
    }

    private fun resolveContactId(contactId: String, lookupKey: String?): String? {
        if (!lookupKey.isNullOrBlank()) {
            val lookupUri = ContactsContract.Contacts.getLookupUri(contactId.toLongOrNull() ?: 0L, lookupKey)
            if (lookupUri != null) {
                contentResolver.query(
                    lookupUri,
                    arrayOf(ContactsContract.Contacts._ID),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        return cursor.getString(0)
                    }
                }
            }
        }
        return querySingleContactHeader(contactId)?.first
    }

    private fun queryPrimaryEmail(contactId: String): String? {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Email.ADDRESS,
            ContactsContract.CommonDataKinds.Email.IS_PRIMARY
        )
        contentResolver.query(
            ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            projection,
            "${ContactsContract.CommonDataKinds.Email.CONTACT_ID} = ?",
            arrayOf(contactId),
            "${ContactsContract.CommonDataKinds.Email.IS_PRIMARY} DESC"
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                return cursor.getString(0)?.trim()?.takeIf { it.isNotEmpty() }
            }
        }
        return null
    }
}
