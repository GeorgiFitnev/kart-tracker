package com.karttracker.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class LaneSettingsSchemaMigration implements ApplicationRunner {

    private final DataSource dataSource;

    @Override
    public void run(ApplicationArguments args) {
        try (Connection connection = dataSource.getConnection()) {
            if (!"MySQL".equalsIgnoreCase(connection.getMetaData().getDatabaseProductName())) return;

            Map<String, Set<String>> uniqueIndexes = new HashMap<>();
            try (ResultSet indexes = connection.getMetaData().getIndexInfo(
                    connection.getCatalog(), null, "lane_settings", true, false)) {
                while (indexes.next()) {
                    String indexName = indexes.getString("INDEX_NAME");
                    String columnName = indexes.getString("COLUMN_NAME");
                    if (indexName != null && columnName != null && !indexes.getBoolean("NON_UNIQUE")) {
                        uniqueIndexes.computeIfAbsent(indexName, ignored -> new HashSet<>()).add(columnName);
                    }
                }
            }

            for (Map.Entry<String, Set<String>> index : uniqueIndexes.entrySet()) {
                if (index.getValue().equals(Set.of("name"))) {
                    String indexName = index.getKey();
                    if (!indexName.matches("[A-Za-z0-9_]+")) {
                        throw new IllegalStateException("Unexpected lane settings index name");
                    }
                    try (Statement statement = connection.createStatement()) {
                        statement.execute("ALTER TABLE lane_settings DROP INDEX `" + indexName + "`");
                    }
                    log.info("Removed legacy global lane-name uniqueness constraint");
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not migrate lane settings schema", e);
        }
    }
}
