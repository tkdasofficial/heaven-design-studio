package com.heaven.design.studio.android.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val typeName: String,
    val createdAt: Long,
    val modifiedAt: Long,
    val lastOpenedAt: Long,
    val isArchived: Boolean = false,
    val summaryDims: String = "",
    val itemCount: Int = 0,
    val documentJson: String,
    val recoveryJson: String? = null,
    val recoveryTimestamp: Long? = null
)
