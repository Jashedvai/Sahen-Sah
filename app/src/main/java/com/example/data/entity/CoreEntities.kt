package com.example.data.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "branches",
    indices = [Index(value = ["code"], unique = true)]
)
data class BranchEntity(
    @PrimaryKey val id: String,
    val code: String,
    val name: String,
    val address: String,
    val phone: String,
    val managerName: String,
    val isActive: Boolean = true,
    val isHeadOffice: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "roles",
    indices = [Index(value = ["name"], unique = true)]
)
data class RoleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val isSystemRole: Boolean,
    val permissionsCsv: String,
    val createdAt: Long
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "users",
    foreignKeys = [
        ForeignKey(
            entity = RoleEntity::class,
            parentColumns = ["id"],
            childColumns = ["roleId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["username"], unique = true),
        Index(value = ["roleId"])
    ]
)
data class UserEntity(
    @PrimaryKey val id: String,
    val username: String,
    val fullName: String,
    val phone: String,
    val passwordHash: String,
    val passwordSalt: String,
    val roleId: String,
    val assignedBranchIdsCsv: String,
    val isActive: Boolean = true,
    val failedAttempts: Int = 0,
    val lockedUntil: Long = 0L,
    val lastLoginAt: Long = 0L,
    val createdAt: Long
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "financial_accounts",
    foreignKeys = [
        ForeignKey(
            entity = BranchEntity::class,
            parentColumns = ["id"],
            childColumns = ["branchId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index(value = ["branchId"])]
)
data class FinancialAccountEntity(
    @PrimaryKey val id: String,
    val branchId: String,
    val name: String,
    val accountType: String, // Cash, Bank, bKash, Nagad, Rocket
    val accountNumberMasked: String,
    val openingBalancePaisa: Long,
    val currentBalancePaisa: Long,
    val isActive: Boolean = true,
    val updatedAt: Long
)
