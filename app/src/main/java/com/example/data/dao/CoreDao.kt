package com.example.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.entity.BranchEntity
import com.example.data.entity.FinancialAccountEntity
import com.example.data.entity.RoleEntity
import com.example.data.entity.UserEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CoreDao {
    @Query("SELECT * FROM branches ORDER BY isHeadOffice DESC, name ASC")
    fun observeBranches(): Flow<List<BranchEntity>>

    @Query("SELECT * FROM branches ORDER BY isHeadOffice DESC, name ASC")
    suspend fun getAllBranchesSync(): List<BranchEntity>

    @Query("SELECT * FROM branches WHERE id = :id LIMIT 1")
    suspend fun getBranchById(id: String): BranchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBranch(branch: BranchEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBranches(branches: List<BranchEntity>)

    @Update
    suspend fun updateBranch(branch: BranchEntity)

    @Query("SELECT * FROM roles ORDER BY isSystemRole DESC, name ASC")
    fun observeRoles(): Flow<List<RoleEntity>>

    @Query("SELECT * FROM roles ORDER BY isSystemRole DESC, name ASC")
    suspend fun getAllRolesSync(): List<RoleEntity>

    @Query("SELECT * FROM roles WHERE id = :roleId LIMIT 1")
    suspend fun getRoleById(roleId: String): RoleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRole(role: RoleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoles(roles: List<RoleEntity>)

    @Update
    suspend fun updateRole(role: RoleEntity)

    @Query("SELECT * FROM users ORDER BY fullName ASC")
    fun observeUsers(): Flow<List<UserEntity>>

    @Query("SELECT * FROM users ORDER BY fullName ASC")
    suspend fun getAllUsersSync(): List<UserEntity>

    @Query("SELECT * FROM users WHERE username = :username LIMIT 1")
    suspend fun getUserByUsername(username: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun getUserById(id: String): UserEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUser(user: UserEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUsers(users: List<UserEntity>)

    @Update
    suspend fun updateUser(user: UserEntity)

    @Query("SELECT * FROM financial_accounts ORDER BY branchId ASC, name ASC")
    fun observeAccounts(): Flow<List<FinancialAccountEntity>>

    @Query("SELECT * FROM financial_accounts ORDER BY branchId ASC, name ASC")
    suspend fun getAllAccountsSync(): List<FinancialAccountEntity>

    @Query("SELECT * FROM financial_accounts WHERE id = :id LIMIT 1")
    suspend fun getAccountById(id: String): FinancialAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccount(account: FinancialAccountEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccounts(accounts: List<FinancialAccountEntity>)

    @Query("UPDATE financial_accounts SET currentBalancePaisa = currentBalancePaisa + :deltaPaisa, updatedAt = :updatedAt WHERE id = :accountId")
    suspend fun adjustAccountBalance(accountId: String, deltaPaisa: Long, updatedAt: Long)

    @Query("DELETE FROM users WHERE id = :userId")
    suspend fun deleteUserById(userId: String)

    @Query("SELECT COUNT(*) FROM users WHERE roleId = :roleId AND isActive = 1")
    suspend fun countActiveUsersByRole(roleId: String): Int

    @Query("DELETE FROM users WHERE id IN (:userIds)")
    suspend fun deleteUsersByIds(userIds: List<String>)

    @Query("DELETE FROM roles WHERE id IN (:roleIds) AND id NOT IN (SELECT DISTINCT roleId FROM users)")
    suspend fun deleteUnusedRolesByIds(roleIds: List<String>)

    @Query("DELETE FROM financial_accounts")
    suspend fun clearAccounts()

    @Query("DELETE FROM users")
    suspend fun clearUsers()

    @Query("DELETE FROM roles")
    suspend fun clearRoles()

    @Query("DELETE FROM branches")
    suspend fun clearBranches()
}
