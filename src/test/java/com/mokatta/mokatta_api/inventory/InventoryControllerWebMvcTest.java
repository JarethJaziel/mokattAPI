package com.mokatta.mokatta_api.inventory;

import com.mokatta.mokatta_api.config.GlobalExceptionHandler;
import com.mokatta.mokatta_api.config.SecurityConfig;
import com.mokatta.mokatta_api.config.jwt.JwtAuthFilter;
import com.mokatta.mokatta_api.config.jwt.JwtService;
import com.mokatta.mokatta_api.inventory.dtos.IngredientResponse;
import com.mokatta.mokatta_api.users.UserRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = InventoryController.class)
@Import({SecurityConfig.class, JwtAuthFilter.class, GlobalExceptionHandler.class})
@TestPropertySource(locations = "classpath:application-test.properties")
class InventoryControllerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InventoryService inventoryService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private JwtService jwtService;

    @Test
    void getInventoryWithoutTokenIsRejected() throws Exception {
        mockMvc.perform(get("/api/inventory"))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @WithMockUser(username = "qa@mokatta.com")
    void getInventoryAuthenticatedReturns200() throws Exception {
        IngredientResponse item = new IngredientResponse(
                UUID.randomUUID().toString(),
                "Cafe en Grano Arabica",
                new BigDecimal("10.00"),
                "kg",
                new BigDecimal("2.00"),
                true,
                false,
                LocalDateTime.now());
        when(inventoryService.findAll()).thenReturn(List.of(item));

        mockMvc.perform(get("/api/inventory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Cafe en Grano Arabica"));
    }

    @Test
    @WithMockUser(username = "qa@mokatta.com")
    void postValidIngredientReturns201Created() throws Exception {
        IngredientResponse created = new IngredientResponse(
                UUID.randomUUID().toString(),
                "Leche de Avena",
                new BigDecimal("12.00"),
                "L",
                new BigDecimal("3.00"),
                true,
                false,
                LocalDateTime.now());
        when(inventoryService.create(any())).thenReturn(created);

        mockMvc.perform(post("/api/inventory")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Leche de Avena",
                                  "quantity": 12.00,
                                  "unit": "L",
                                  "minStock": 3.00
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Leche de Avena"));
    }

    @Test
    @WithMockUser(username = "qa@mokatta.com")
    void postInvalidBoundaryValuesReturn400BadRequest() throws Exception {
        String longName = "A".repeat(151);

        mockMvc.perform(post("/api/inventory")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "quantity": 5.00,
                                  "unit": "kg",
                                  "minStock": 1.00
                                }
                                """.formatted(longName)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(post("/api/inventory")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Azucar",
                                  "quantity": -0.01,
                                  "unit": "kg",
                                  "minStock": 1.00
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "qa@mokatta.com")
    void patchAdjustZeroOrNegativeAmountReturns400BadRequest() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(patch("/api/inventory/{id}/adjust", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "type": "ADD",
                                  "amount": 0.00
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/inventory/{id}/adjust", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "type": "ADD",
                                  "amount": -1.00
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Tag("known-defect")
    @WithMockUser(username = "qa@mokatta.com")
    void patchUpdateWithBlankSpacesShouldReturn400_INC0004() throws Exception {
        UUID id = UUID.randomUUID();
        when(inventoryService.update(any(), any())).thenReturn(new IngredientResponse(
                id.toString(), "      ", new BigDecimal("10.00"), "kg", new BigDecimal("2.00"),
                true, false, LocalDateTime.now()));

        mockMvc.perform(patch("/api/inventory/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "      ",
                                  "unit": "kg",
                                  "minStock": 2.00
                                }
                                """))
                .andExpect(status().isBadRequest());
    }
}
