package com.ameen.aibuilderstudio.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "projects")
data class Project(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "file_meta",
    primaryKeys = ["projectId", "path"],
    foreignKeys = [ForeignKey(entity = Project::class, parentColumns = ["id"], childColumns = ["projectId"], onDelete = ForeignKey.CASCADE)],
)
data class FileMeta(val projectId: Long, val path: String, val size: Long, val updatedAt: Long)

@Entity(tableName = "preferences")
data class Preference(@PrimaryKey val key: String, val value: String)

@Entity(tableName = "builds")
data class BuildRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val projectName: String,
    val kind: String,
    val status: String,
    val log: String,
    val artifactPath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "deployments")
data class DeploymentRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val projectName: String,
    val target: String,
    val status: String,
    val url: String,
    val log: String,
    val snapshotPath: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Dao
interface StudioDao {
    @Query("SELECT * FROM projects ORDER BY createdAt DESC") fun projects(): Flow<List<Project>>
    @Query("SELECT * FROM projects WHERE id = :id") suspend fun project(id: Long): Project?
    @Insert suspend fun insert(p: Project): Long
    @Query("DELETE FROM projects WHERE id = :id") suspend fun deleteProject(id: Long)

    @Query("DELETE FROM file_meta WHERE projectId = :id") suspend fun clearFiles(id: Long)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertFiles(files: List<FileMeta>)
    @Transaction
    suspend fun replaceFiles(id: Long, files: List<FileMeta>) { clearFiles(id); insertFiles(files) }

    @Query("SELECT value FROM preferences WHERE `key` = :key") suspend fun pref(key: String): String?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun setPref(p: Preference)

    @Query("SELECT * FROM builds ORDER BY createdAt DESC") fun builds(): Flow<List<BuildRecord>>
    @Insert suspend fun insert(b: BuildRecord): Long

    @Query("SELECT * FROM deployments ORDER BY createdAt DESC") fun deployments(): Flow<List<DeploymentRecord>>
    @Insert suspend fun insert(d: DeploymentRecord): Long
}

@Database(
    entities = [Project::class, FileMeta::class, Preference::class, BuildRecord::class, DeploymentRecord::class],
    version = 1, exportSchema = false,
)
abstract class StudioDb : RoomDatabase() {
    abstract fun dao(): StudioDao
    companion object {
        fun create(context: Context): StudioDb =
            Room.databaseBuilder(context, StudioDb::class.java, "studio.db").build()
    }
}
