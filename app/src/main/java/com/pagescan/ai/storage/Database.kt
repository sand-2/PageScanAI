package com.pagescan.ai.storage

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String,
    val totalPages: Int,
    val startPage: Int,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "scans")
data class ScanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    val captureNumber: Int,
    val firstPage: Int,
    val secondPage: Int,
    val status: String,
    val details: String,
    val imagePath: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface ScannerDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveBook(book: BookEntity)
    @Insert suspend fun addScan(scan: ScanEntity)
    @Query("SELECT * FROM books ORDER BY createdAt DESC") fun books(): Flow<List<BookEntity>>
    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1") suspend fun book(bookId: String): BookEntity?
    @Query("SELECT * FROM scans WHERE bookId = :bookId ORDER BY id DESC") fun scans(bookId: String): Flow<List<ScanEntity>>
    @Query("SELECT * FROM scans WHERE bookId = :bookId ORDER BY id DESC") suspend fun scansNow(bookId: String): List<ScanEntity>
    @Query("SELECT * FROM books WHERE title LIKE '%' || :query || '%' OR author LIKE '%' || :query || '%' LIMIT 20") suspend fun searchBooks(query: String): List<BookEntity>
    @Query("SELECT * FROM scans WHERE bookId = :bookId AND (details LIKE '%' || :query || '%' OR status LIKE '%' || :query || '%' OR firstPage = :page OR secondPage = :page) ORDER BY id DESC LIMIT 20") suspend fun searchScans(bookId: String, query: String, page: Int): List<ScanEntity>
}

@Database(entities = [BookEntity::class, ScanEntity::class], version = 1, exportSchema = false)
abstract class PageScanDatabase : RoomDatabase() {
    abstract fun scannerDao(): ScannerDao

    companion object {
        @Volatile private var instance: PageScanDatabase? = null
        fun get(context: Context): PageScanDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, PageScanDatabase::class.java, "pagescan.db").build().also { instance = it }
        }
    }
}
