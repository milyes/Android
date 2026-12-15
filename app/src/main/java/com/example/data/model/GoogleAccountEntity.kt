package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "google_accounts")
data class GoogleAccountEntity(
    @PrimaryKey val email: String,
    val displayName: String? = null,
    val photoUrl: String? = null,
    val provider: String = "Google Identity + OAuth2",
    val driveAuthorized: Boolean = false,
    val driveFolderId: String? = null,
    val storageUsedBytes: Long = 0L,
    val storageLimitBytes: Long = 0L,
    val isActive: Boolean = false,
    val lastLoginAt: Long = System.currentTimeMillis()
)
