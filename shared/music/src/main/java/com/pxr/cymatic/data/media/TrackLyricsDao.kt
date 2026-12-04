package com.pxr.cymatic.data.media

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

@Entity(
    tableName = "track_lyrics",
    foreignKeys = [
        ForeignKey(
            entity = AudioEntity::class,
            parentColumns = ["id"],
            childColumns = ["audioId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
)
internal data class TrackLyricsEntity(
    @PrimaryKey val audioId: Long,
    val trackVersion: Long,
    val payload: String,
    @ColumnInfo(defaultValue = "0") val timingVersion: Int,
)

@Dao
internal interface TrackLyricsDao {
    @Query("SELECT * FROM track_lyrics WHERE audioId = :audioId AND trackVersion = :version")
    suspend fun get(audioId: Long, version: Long): TrackLyricsEntity?

    @Upsert
    suspend fun save(lyrics: TrackLyricsEntity)

    @Query(
        """
        SELECT audio_files.* FROM audio_files
        LEFT JOIN track_lyrics ON track_lyrics.audioId = audio_files.id
            AND track_lyrics.trackVersion = audio_files.date_modified
        WHERE audio_files.sourceId IS NOT NULL AND audio_files.remoteId IS NOT NULL
            AND audio_files.offlineUri IS NOT NULL
            AND (
                track_lyrics.audioId IS NULL OR track_lyrics.timingVersion < :timingVersion
                OR (audio_files.sourceId IN (:subsonicSourceIds)
                    AND track_lyrics.timingVersion < :languageVersion)
            )
        ORDER BY audio_files.id
        """
    )
    suspend fun pendingDownloads(
        timingVersion: Int,
        subsonicSourceIds: List<String>,
        languageVersion: Int,
    ): List<AudioEntity>
}
