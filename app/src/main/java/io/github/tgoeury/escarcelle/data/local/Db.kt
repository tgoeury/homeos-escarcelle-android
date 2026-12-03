package io.github.tgoeury.escarcelle.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Stockage local en documents (ADR-036) : chaque objet synchronisé est une ligne, son `data`
 * est le JSON échangé avec le serveur. `dirty` marque les modifications locales à envoyer.
 */
@Entity(
    tableName = "doc",
    primaryKeys = ["entity", "id"],
    indices = [Index("entity", "deleted"), Index("dirty"), Index("entity", "day")],
)
data class Doc(
    val entity: String,
    val id: String,
    val data: String,
    /** Métadonnées serveur (révision, champs calculés) en JSON ; null si jamais synchronisé. */
    val meta: String? = null,
    /** Horodatage de la dernière modification, ms UTC : base de « la dernière gagne ». */
    val updatedAt: Long,
    val updatedBy: String? = null,
    val deviceId: String? = null,
    val deleted: Boolean = false,
    val revision: Long = 0,
    val dirty: Boolean = false,
    /** Motif du refus par le serveur ; l'objet n'est plus renvoyé tant qu'il n'est pas modifié. */
    val syncError: String? = null,
    /** Date métier (opérations, versements…) pour les requêtes par période. */
    val day: String? = null,
)

@Dao
interface DocDao {
    @Query("SELECT * FROM doc WHERE entity = :entity AND deleted = 0")
    fun observe(entity: String): Flow<List<Doc>>

    @Query("SELECT * FROM doc WHERE entity = :entity AND deleted = 0 AND day >= :from AND day < :to")
    fun observeBetween(entity: String, from: String, to: String): Flow<List<Doc>>

    @Query("SELECT * FROM doc WHERE entity = :entity AND deleted = 0")
    suspend fun all(entity: String): List<Doc>

    @Query("SELECT * FROM doc WHERE entity = :entity AND id = :id")
    suspend fun get(entity: String, id: String): Doc?

    @Query("SELECT * FROM doc WHERE entity = :entity AND id = :id")
    fun observeOne(entity: String, id: String): Flow<Doc?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(doc: Doc)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putAll(docs: List<Doc>)

    @Query("SELECT * FROM doc WHERE dirty = 1")
    suspend fun dirty(): List<Doc>

    @Query("SELECT COUNT(*) FROM doc WHERE dirty = 1")
    fun observeDirtyCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM doc WHERE syncError IS NOT NULL")
    fun observeErrorCount(): Flow<Int>

    @Query("UPDATE doc SET dirty = 0, syncError = NULL WHERE entity = :entity AND id = :id AND updatedAt = :updatedAt")
    suspend fun markClean(entity: String, id: String, updatedAt: Long)

    @Query("UPDATE doc SET dirty = 0, syncError = :error WHERE entity = :entity AND id = :id AND updatedAt = :updatedAt")
    suspend fun markError(entity: String, id: String, updatedAt: Long, error: String)

    @Query("DELETE FROM doc")
    suspend fun clear()

    @Transaction
    suspend fun replaceAll(docs: List<Doc>) {
        putAll(docs)
    }
}

@Database(entities = [Doc::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun docs(): DocDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "escarcelle.db").build()
    }
}
