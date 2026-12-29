package com.open.spring.mvc.multiplayer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** PUT /api/players/location must take whole numbers: JavaScript writes 100.0 as 100. */
class PlayerLocationTest {

    @Test
    void wholeAndDecimalCoordinatesAreSaved() throws Exception {
        PlayerRepository players = mock(PlayerRepository.class);
        when(players.findByUid("ada")).thenReturn(Optional.of(new Player("ada", "online")));
        when(players.save(any(Player.class))).thenAnswer(call -> call.getArgument(0));
        PlayerController controller = new PlayerController();
        ReflectionTestUtils.setField(controller, "playerRepository", players);

        MockMvcBuilders.standaloneSetup(controller).build()
                .perform(put("/api/players/location").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"uid\":\"ada\",\"x\":100,\"y\":20.5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.x").value(100.0))
                .andExpect(jsonPath("$.y").value(20.5));
    }
}
