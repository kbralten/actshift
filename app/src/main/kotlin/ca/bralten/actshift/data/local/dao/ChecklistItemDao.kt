package ca.bralten.actshift.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import ca.bralten.actshift.data.local.entity.ChecklistItemEntity
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface ChecklistItemDao {
  @Query("SELECT * FROM checklist_items ORDER BY isActive DESC, sortOrder ASC, id ASC")
  fun observeAll(): Flow<List<ChecklistItemEntity>>

  @Query("SELECT * FROM checklist_items WHERE isActive = 1 ORDER BY sortOrder ASC, id ASC")
  fun observeActive(): Flow<List<ChecklistItemEntity>>

  @Query("SELECT * FROM checklist_items WHERE isActive = 1 ORDER BY sortOrder ASC, id ASC")
  suspend fun getAllActive(): List<ChecklistItemEntity>

  @Query("SELECT * FROM checklist_items ORDER BY isActive DESC, sortOrder ASC, id ASC")
  suspend fun getAll(): List<ChecklistItemEntity>

  @Query("SELECT * FROM checklist_items WHERE id = :id")
  suspend fun getById(id: Long): ChecklistItemEntity?

  @Query("SELECT MAX(sortOrder) FROM checklist_items WHERE isActive = 1")
  suspend fun getMaxSortOrder(): Int?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(item: ChecklistItemEntity): Long

  @Update
  suspend fun update(item: ChecklistItemEntity)

  @Query("DELETE FROM checklist_items WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query(
    """
    UPDATE checklist_items
    SET nextAvailableDate = :nextAvailableDate,
        deferredUntilDate = :deferredUntilDate
    WHERE id = :id
    """,
  )
  suspend fun updateAvailability(
    id: Long,
    nextAvailableDate: LocalDate,
    deferredUntilDate: LocalDate?,
  )

  @Query("UPDATE checklist_items SET sortOrder = :sortOrder WHERE id = :id")
  suspend fun updateSortOrder(id: Long, sortOrder: Int)

  @Query("UPDATE checklist_items SET isActive = :isActive WHERE id = :id")
  suspend fun setActive(id: Long, isActive: Boolean)
}
