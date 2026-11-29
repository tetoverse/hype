package com.hype.live;

import com.hype.config.HypeConfig;

public interface LiveProvider {
    void connect(HypeConfig.ConnectionConfig config, Listener listener);

    void disconnect();

    boolean isConnected();

    interface Listener {
        void onConnecting();

        void onConnected(String roomInfo);

        void onDisconnected(String reason);

        void onError(String message);

        void onEvent(LiveEvent event);

        void onRoomStats(int viewers, int totalLikes);
    }
}
