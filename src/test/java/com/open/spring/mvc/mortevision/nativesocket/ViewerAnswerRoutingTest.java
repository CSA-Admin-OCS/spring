package com.open.spring.mvc.mortevision.nativesocket;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

/** The broadcaster's answer to one viewer must reach that viewer only. */
class ViewerAnswerRoutingTest {

    private static WebSocketSession session(WebSocketHandler handler, String id) throws Exception {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.isOpen()).thenReturn(true);
        handler.afterConnectionEstablished(session);
        return session;
    }

    @Test
    void anAnswerGoesOnlyToTheViewerItIsFor() throws Exception {
        WebSocketHandler handler = new WebSocketHandler();
        WebSocketSession broadcaster = session(handler, "broadcaster");
        WebSocketSession viewer = session(handler, "viewer");
        WebSocketSession otherViewer = session(handler, "other-viewer");
        handler.broadcasterID = "broadcaster";

        handler.handleTextMessage(broadcaster, new TextMessage(
                "{\"context\":\"viewerAcceptClient\",\"sdp\":\"answer\",\"returnID\":\"viewer\"}"));

        verify(viewer).sendMessage(any());
        verify(otherViewer, never()).sendMessage(any());
        verify(broadcaster, never()).sendMessage(any());
    }
}
