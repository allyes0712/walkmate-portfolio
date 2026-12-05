package com.example.chatagent.platform.database;

import android.content.Context;
import androidx.room.Database;
import androidx.room.RoomDatabase;
import com.example.chatagent.feature.history.data.db.*;
import com.example.chatagent.capability.music.data.db.*;
import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.feature.memory.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

/** Single physical DB; domain DAOs retain their existing tables during consolidation. */
@Database(entities={HistoryRecordEntity.class,HistoryRoutePointEntity.class,HistorySubRouteEntity.class,HistoryPlaylistEntity.class,
    StorageStateEntity.class,EmbeddingStampEntity.class,HistorySearchEntity.class,WeatherSnapshotEntity.class,HistoryEmbeddingEntity.class,
    LocationCellEntity.class,LocationAliasEntity.class,LocationCellAliasEntity.class,HistoryLocationCellEntity.class,
    MediaTrackEntity.class,MediaPlaybackEntity.class,MediaAnalysisRunEntity.class,MediaAnalysisScoreEntity.class,
    MediaTempoMeasurementEntity.class,MediaAggregateScoreEntity.class,ConversationEntity.class,ChatMessageEntity.class,
    MessageContextLinkEntity.class,AtomicClaimEntity.class,EpisodeSummaryEntity.class,PendingExtractionEntity.class,
    PendingHistorySelectionEntity.class,MemoryTopicAssignmentEntity.class,
    MessageEntityLinkEntity.class,ClaimEntityLinkEntity.class,
    ConversationStatementEntity.class,ConversationStatementFieldEntity.class,ConversationStatementHistoryLinkEntity.class,
    RecommendationEventEntity.class,
    ProfileEntryEntity.class,RouteUtteranceEntity.class,RouteUtteranceTargetEntity.class,
    MemoryTopicAliasEntity.class,MemoryClaimRelationEntity.class,MemoryGraphStateEntity.class},views={ConversationFieldRecordRow.class},version=26,exportSchema=true)
public abstract class AppDatabase extends RoomDatabase {
    public abstract HistoryRecordDao historyRecordDao();
    public abstract HistorySearchDao historySearchDao();
    public abstract LocationAliasDao locationAliasDao();
    public abstract MediaAnalysisDao mediaAnalysisDao();
    public abstract AiMemoryDao aiMemoryDao();
    public static AppDatabase getInstance(Context context) { return AppDatabaseProvider.get(context); }
}
