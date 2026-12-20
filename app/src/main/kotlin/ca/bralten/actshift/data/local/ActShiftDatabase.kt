package ca.bralten.actshift.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import ca.bralten.actshift.data.local.dao.ActivationLogDao
import ca.bralten.actshift.data.local.dao.ActivityTemplateDao
import ca.bralten.actshift.data.local.dao.ChecklistDailyLogDao
import ca.bralten.actshift.data.local.dao.ChecklistItemDao
import ca.bralten.actshift.data.local.dao.QuickIdeaDao
import ca.bralten.actshift.data.local.dao.ScheduledActivityDao
import ca.bralten.actshift.data.local.entity.ActivationLogEntity
import ca.bralten.actshift.data.local.entity.ActivityTemplateEntity
import ca.bralten.actshift.data.local.entity.ChecklistDailyLogEntity
import ca.bralten.actshift.data.local.entity.ChecklistItemEntity
import ca.bralten.actshift.data.local.entity.QuickIdeaEntity
import ca.bralten.actshift.data.local.entity.ScheduledActivityEntity

@Database(
  entities = [
    ActivityTemplateEntity::class,
    ScheduledActivityEntity::class,
    ActivationLogEntity::class,
    QuickIdeaEntity::class,
    ChecklistItemEntity::class,
    ChecklistDailyLogEntity::class,
  ],
  version = 3,
  exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class ActShiftDatabase : RoomDatabase() {
  abstract fun activityTemplateDao(): ActivityTemplateDao

  abstract fun scheduledActivityDao(): ScheduledActivityDao

  abstract fun activationLogDao(): ActivationLogDao

  abstract fun quickIdeaDao(): QuickIdeaDao

  abstract fun checklistItemDao(): ChecklistItemDao

  abstract fun checklistDailyLogDao(): ChecklistDailyLogDao

  companion object {
    val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `quick_ideas` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `title` TEXT NOT NULL,
              `durationMinutes` INTEGER NOT NULL,
              `category` TEXT NOT NULL,
              `energyLevel` TEXT NOT NULL,
              `isStarter` INTEGER NOT NULL,
              `starterKey` TEXT
            )
            """.trimIndent(),
          )
        }
      }

    val MIGRATION_2_3 =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `checklist_items` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `title` TEXT NOT NULL,
              `note` TEXT,
              `cadenceType` TEXT NOT NULL,
              `intervalMinDays` INTEGER NOT NULL,
              `intervalMaxDays` INTEGER NOT NULL,
              `nudgeTimeMinutes` INTEGER,
              `isActive` INTEGER NOT NULL,
              `sortOrder` INTEGER NOT NULL,
              `createdLogicalDate` TEXT NOT NULL,
              `nextAvailableDate` TEXT NOT NULL,
              `deferredUntilDate` TEXT
            )
            """.trimIndent(),
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_checklist_items_isActive_sortOrder` ON `checklist_items` (`isActive`, `sortOrder`)",
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_checklist_items_nextAvailableDate` ON `checklist_items` (`nextAvailableDate`)",
          )
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `checklist_daily_logs` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `itemId` INTEGER NOT NULL,
              `logicalDate` TEXT NOT NULL,
              `status` TEXT NOT NULL,
              `actedAtMillis` INTEGER,
              `previousNextAvailableDate` TEXT,
              FOREIGN KEY(`itemId`) REFERENCES `checklist_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
          )
          db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_checklist_daily_logs_itemId_logicalDate` ON `checklist_daily_logs` (`itemId`, `logicalDate`)",
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_checklist_daily_logs_logicalDate` ON `checklist_daily_logs` (`logicalDate`)",
          )
          db.execSQL(
            "ALTER TABLE `scheduled_activities` ADD COLUMN `linkedChecklistItemId` INTEGER",
          )
        }
      }

    fun create(context: Context): ActShiftDatabase =
      Room.databaseBuilder(
        context.applicationContext,
        ActShiftDatabase::class.java,
        "actshift.db",
      )
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
        .build()
  }
}
