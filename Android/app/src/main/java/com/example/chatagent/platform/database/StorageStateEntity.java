package com.example.chatagent.platform.database;
import androidx.annotation.NonNull;
import androidx.room.*;
@Entity(tableName="storage_state")
public class StorageStateEntity {
    @PrimaryKey @NonNull public final String name;
    @NonNull public final String value;
    public StorageStateEntity(@NonNull String name, @NonNull String value) { this.name=name; this.value=value; }
}
