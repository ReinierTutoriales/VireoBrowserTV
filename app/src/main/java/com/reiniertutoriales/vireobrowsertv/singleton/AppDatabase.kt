package com.reiniertutoriales.vireobrowsertv.singleton

import androidx.room3.Database
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.room3.RoomDatabase
import com.reiniertutoriales.vireobrowsertv.VireoBrowserTVApp
import com.reiniertutoriales.vireobrowsertv.model.Download
import com.reiniertutoriales.vireobrowsertv.model.Favorite
import com.reiniertutoriales.vireobrowsertv.model.HistoryItem
import com.reiniertutoriales.vireobrowsertv.model.SiteSettings
import com.reiniertutoriales.vireobrowsertv.model.BrowserTab
import com.reiniertutoriales.vireobrowsertv.model.dao.DownloadDao
import com.reiniertutoriales.vireobrowsertv.model.dao.FavoriteDao
import com.reiniertutoriales.vireobrowsertv.model.dao.VisitDao
import com.reiniertutoriales.vireobrowsertv.model.dao.SiteSettingsDao
import com.reiniertutoriales.vireobrowsertv.model.dao.TabDao

/**
 * The browser's database, "main.db", at schema 20 (app/schemas/.../20.json). Installs from before
 * 2.0.13 are at schema 19 and move to 20 through [SchemaMigrations.FROM_19_TO_20], keeping their rows.
 * A later schema change raises the version and adds its migration, tested against the exported JSON.
 */
@Database(
    entities = [Download::class, Favorite::class, HistoryItem::class, BrowserTab::class, SiteSettings::class],
    version = 20,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao
    abstract fun visitDao(): VisitDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun tabDao(): TabDao
    abstract fun siteSettingsDao(): SiteSettingsDao

    companion object {
        const val FILE_NAME = "main.db"

        val db: AppDatabase by lazy {
            Room.databaseBuilder(VireoBrowserTVApp.instance, AppDatabase::class.java, FILE_NAME)
                .addMigrations(SchemaMigrations.FROM_19_TO_20)
                .setDriver(AndroidSQLiteDriver()).build()
        }
    }
}
