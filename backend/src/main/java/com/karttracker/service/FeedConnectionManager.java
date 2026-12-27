package com.karttracker.service;

import com.karttracker.model.Lap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
public class FeedConnectionManager {

    private final Map<String, Connection> connections = new ConcurrentHashMap<>();
    private final ObjectProvider<ApexTimingClient> apexClients;
    private final ObjectProvider<HammerTimingClient> hammerClients;

    public FeedConnectionManager(
            ObjectProvider<ApexTimingClient> apexClients,
            ObjectProvider<HammerTimingClient> hammerClients) {
        this.apexClients = apexClients;
        this.hammerClients = hammerClients;
    }

    public TimingWebSocketClient subscribe(
            Lap.TimingSource provider, String feedUrl, String sessionId, String origin) {
        String key = key(provider, feedUrl);
        Connection connection = connections.computeIfAbsent(key, ignored -> new Connection(
                provider == Lap.TimingSource.APEX_TIMING
                        ? apexClients.getObject()
                        : hammerClients.getObject()));
        connection.sessionIds.add(sessionId);
        connection.client.subscribeSession(sessionId);
        if (!connection.client.isConnected()) {
            if (provider == Lap.TimingSource.APEX_TIMING) {
                ((ApexTimingClient) connection.client).connect(feedUrl, origin);
            } else {
                ((HammerTimingClient) connection.client).connect(feedUrl);
            }
        }
        return connection.client;
    }

    public void unsubscribe(String providerFeedUrlKey) {
        Connection connection = connections.get(providerFeedUrlKey);
        if (connection != null && connection.sessionIds.isEmpty()) {
            connections.remove(providerFeedUrlKey);
            connection.client.disconnect();
        }
    }

    public void unsubscribe(Lap.TimingSource provider, String feedUrl, String sessionId) {
        String key = key(provider, feedUrl);
        Connection connection = connections.get(key);
        if (connection == null) return;
        connection.sessionIds.remove(sessionId);
        connection.client.unsubscribeSession(sessionId);
        if (connection.sessionIds.isEmpty()) {
            connections.remove(key);
            connection.client.disconnect();
            log.info("Closed feed connection {} after its last session ended", key);
        }
    }

    public int subscriptionCount(Lap.TimingSource provider, String feedUrl) {
        Connection connection = connections.get(key(provider, feedUrl));
        return connection == null ? 0 : connection.sessionIds.size();
    }

    public static String key(Lap.TimingSource provider, String feedUrl) {
        String normalized = feedUrl == null ? "" : feedUrl.trim().toLowerCase(Locale.ROOT);
        return provider.name() + "|" + normalized;
    }

    private record Connection(TimingWebSocketClient client, Set<String> sessionIds) {
        private Connection(TimingWebSocketClient client) {
            this(client, ConcurrentHashMap.newKeySet());
        }
    }
}
