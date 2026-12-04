package com.winlator.mediacodec;

import com.winlator.xconnector.ConnectedClient;
import com.winlator.xconnector.ConnectionHandler;

public class MediaCodecConnectionHandler implements ConnectionHandler {
    @Override
    public void handleNewConnection(ConnectedClient client) {
        client.setTag(new VideoEncoder());
    }

    @Override
    public void handleConnectionShutdown(ConnectedClient client) {
        if (client.getTag() != null) ((VideoEncoder)client.getTag()).release();
    }
}
