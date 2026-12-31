package studio.bloodshot.data

import android.content.Context
import androidx.room.*
import studio.bloodshot.core.document.Canvas
import studio.bloodshot.core.storage.ProjectEntry
import studio.bloodshot.core.storage.ProjectIndex

@Entity(tableName = "films")
data class FilmRow(@PrimaryKey val id: String, val title: String, val width: Int, val height: Int, val shots: Int, val changedAt: String) {
    constructor(e: ProjectEntry) : this(e.id, e.title, e.canvas.width, e.canvas.height, e.shots, e.changedAt)
    fun entry() = ProjectEntry(id, title, Canvas(width, height), shots, changedAt)
}

@Dao
abstract class FilmDao {
    @Query("SELECT * FROM films ORDER BY changedAt DESC") abstract fun all(): List<FilmRow>
    @Upsert abstract fun put(rows: List<FilmRow>)
    @Query("DELETE FROM films WHERE id = :id") abstract fun remove(id: String)
    @Query("DELETE FROM films") abstract fun clear()
    @Transaction open fun replaceAll(rows: List<FilmRow>) { clear(); put(rows) }
}

@Database(entities = [FilmRow::class], version = 1, exportSchema = false)
abstract class StudioDatabase : RoomDatabase() { abstract fun films(): FilmDao }

/** The films list. It is only a copy of what the folders say, so a new layout may drop it: the app rebuilds it at every start. */
class RoomIndex(private val dao: FilmDao) : ProjectIndex {
    override fun all() = dao.all().map { it.entry() }
    override fun put(entry: ProjectEntry) = dao.put(listOf(FilmRow(entry)))
    override fun remove(id: String) = dao.remove(id)
    override fun replaceAll(entries: List<ProjectEntry>) = dao.replaceAll(entries.map(::FilmRow))

    companion object {
        fun open(ctx: Context) = RoomIndex(Room.databaseBuilder(ctx, StudioDatabase::class.java, "index.db").fallbackToDestructiveMigration(true).build().films())
    }
}
