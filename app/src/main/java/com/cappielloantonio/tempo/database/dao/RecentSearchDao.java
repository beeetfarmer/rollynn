package com.cappielloantonio.tempo.database.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.cappielloantonio.tempo.model.RecentSearch;

import java.util.List;

@Dao
public interface RecentSearchDao {
    @Query("SELECT * FROM recent_search ORDER BY timestamp DESC LIMIT :limit")
    List<RecentSearch> getRecent(int limit);

    @Query("SELECT * FROM recent_search ORDER BY search DESC LIMIT :limit")
    List<RecentSearch> getAlpha(int limit);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(RecentSearch search);

    /** Keeps only the newest [keep] entries. */
    @Query("DELETE FROM recent_search WHERE search NOT IN (SELECT search FROM recent_search ORDER BY timestamp DESC LIMIT :keep)")
    void trim(int keep);

    @Query("DELETE FROM recent_search WHERE search = :search")
    void delete(String search);

    @Query("DELETE FROM recent_search")
    void deleteAll();
}
