package com.mokatta.mokatta_api.inventory;

import com.mokatta.mokatta_api.inventory.dtos.AdjustStockRequest;
import com.mokatta.mokatta_api.inventory.dtos.CreateIngredientRequest;
import com.mokatta.mokatta_api.inventory.dtos.IngredientResponse;
import com.mokatta.mokatta_api.inventory.dtos.UpdateIngredientRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock
    private IngredientRepository ingredientRepository;

    @InjectMocks
    private InventoryService inventoryService;

    private UUID ingredientId;
    private Ingredient coffeeBean;

    @BeforeEach
    void setUp() {
        ingredientId = UUID.randomUUID();
        coffeeBean = Ingredient.builder()
                .id(ingredientId)
                .name("Cafe en Grano Arabica")
                .quantity(new BigDecimal("10.00"))
                .unit("kg")
                .minStock(new BigDecimal("2.00"))
                .active(true)
                .updatedAt(LocalDateTime.now())
                .build();
    }

    @Test
    void findAllMapsActiveIngredientsAndComputesLowStockFlag() {
        Ingredient atExactBoundary = Ingredient.builder()
                .id(UUID.randomUUID())
                .name("Canela Molida")
                .quantity(new BigDecimal("2.00"))
                .unit("kg")
                .minStock(new BigDecimal("2.00"))
                .active(true)
                .updatedAt(LocalDateTime.now())
                .build();

        when(ingredientRepository.findByActiveTrue()).thenReturn(List.of(coffeeBean, atExactBoundary));

        List<IngredientResponse> result = inventoryService.findAll();

        assertThat(result).hasSize(2);
        assertThat(result.get(0).isLowStock()).isFalse();
        assertThat(result.get(1).isLowStock()).isTrue();
    }

    @Test
    void findLowStockDelegatesToRepository() {
        coffeeBean.setQuantity(new BigDecimal("1.50"));
        when(ingredientRepository.findLowStockIngredients()).thenReturn(List.of(coffeeBean));

        List<IngredientResponse> result = inventoryService.findLowStock();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getName()).isEqualTo("Cafe en Grano Arabica");
        assertThat(result.get(0).isLowStock()).isTrue();
    }

    @Test
    void findByIdReturnsResponseOrThrowsWhenMissing() {
        when(ingredientRepository.findById(ingredientId)).thenReturn(Optional.of(coffeeBean));
        IngredientResponse found = inventoryService.findById(ingredientId);
        assertThat(found.getId()).isEqualTo(ingredientId.toString());

        UUID missingId = UUID.randomUUID();
        when(ingredientRepository.findById(missingId)).thenReturn(Optional.empty());
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> inventoryService.findById(missingId));
        assertThat(ex.getMessage()).isEqualTo("Ingredient not found");
    }

    @Test
    void createSavesValidIngredientWithActiveTrue() {
        CreateIngredientRequest request = new CreateIngredientRequest();
        request.setName("Vainilla Liquida");
        request.setQuantity(new BigDecimal("5.00"));
        request.setUnit("L");
        request.setMinStock(new BigDecimal("1.00"));

        when(ingredientRepository.existsByNameAndActiveTrue("Vainilla Liquida")).thenReturn(false);
        when(ingredientRepository.save(any(Ingredient.class))).thenAnswer(inv -> {
            Ingredient saved = inv.getArgument(0);
            saved.setId(UUID.randomUUID());
            saved.setUpdatedAt(LocalDateTime.now());
            return saved;
        });

        IngredientResponse created = inventoryService.create(request);
        assertThat(created.getName()).isEqualTo("Vainilla Liquida");
        assertThat(created.isActive()).isTrue();
    }

    @Test
    void createRejectsActiveDuplicateNameWithoutSaving() {
        when(ingredientRepository.existsByNameAndActiveTrue("Cafe en Grano Arabica")).thenReturn(true);
        CreateIngredientRequest dupRequest = new CreateIngredientRequest();
        dupRequest.setName("Cafe en Grano Arabica");
        dupRequest.setQuantity(new BigDecimal("3.00"));
        dupRequest.setUnit("kg");
        dupRequest.setMinStock(new BigDecimal("1.00"));

        assertThrows(IllegalArgumentException.class, () -> inventoryService.create(dupRequest));
        verify(ingredientRepository, never()).save(any(Ingredient.class));
    }

    @Test
    void updatePartiallyUpdatesMetadataWithoutModifyingQuantity() {
        UpdateIngredientRequest request = new UpdateIngredientRequest();
        request.setMinStock(new BigDecimal("4.50"));

        when(ingredientRepository.findById(ingredientId)).thenReturn(Optional.of(coffeeBean));
        when(ingredientRepository.save(any(Ingredient.class))).thenAnswer(inv -> inv.getArgument(0));

        IngredientResponse updated = inventoryService.update(ingredientId, request);

        assertThat(updated.getMinStock()).isEqualByComparingTo("4.50");
        assertThat(updated.getQuantity()).isEqualByComparingTo("10.00");
        assertThat(updated.getName()).isEqualTo("Cafe en Grano Arabica");
    }

    @Test
    void adjustStockAddsAndSubtractsToExactZeroBoundary() {
        when(ingredientRepository.findById(ingredientId)).thenReturn(Optional.of(coffeeBean));
        when(ingredientRepository.save(any(Ingredient.class))).thenAnswer(inv -> inv.getArgument(0));

        AdjustStockRequest addReq = new AdjustStockRequest();
        addReq.setType(AdjustStockRequest.AdjustType.ADD);
        addReq.setAmount(new BigDecimal("5.00"));

        IngredientResponse afterAdd = inventoryService.adjustStock(ingredientId, addReq);
        assertThat(afterAdd.getQuantity()).isEqualByComparingTo("15.00");

        AdjustStockRequest subReq = new AdjustStockRequest();
        subReq.setType(AdjustStockRequest.AdjustType.SUBTRACT);
        subReq.setAmount(new BigDecimal("15.00"));

        IngredientResponse afterSub = inventoryService.adjustStock(ingredientId, subReq);
        assertThat(afterSub.getQuantity()).isEqualByComparingTo("0.00");
        assertThat(afterSub.isLowStock()).isTrue();
    }

    @Test
    void adjustStockOverdraftByOneCentThrowsAndDoesNotSave() {
        when(ingredientRepository.findById(ingredientId)).thenReturn(Optional.of(coffeeBean));

        AdjustStockRequest overdraft = new AdjustStockRequest();
        overdraft.setType(AdjustStockRequest.AdjustType.SUBTRACT);
        overdraft.setAmount(new BigDecimal("10.01"));

        assertThrows(IllegalArgumentException.class,
                () -> inventoryService.adjustStock(ingredientId, overdraft));
        verify(ingredientRepository, never()).save(any(Ingredient.class));
    }

    @Test
    void toggleActiveFlipsActiveFlag() {
        when(ingredientRepository.findById(ingredientId)).thenReturn(Optional.of(coffeeBean));
        when(ingredientRepository.save(any(Ingredient.class))).thenAnswer(inv -> inv.getArgument(0));

        inventoryService.toggleActive(ingredientId);

        assertThat(coffeeBean.isActive()).isFalse();
        verify(ingredientRepository).save(coffeeBean);
    }

    // ---- Pruebas honestas que documentan defectos abiertos del SUT ----

    @Test
    @Tag("known-defect")
    void updateWithBlankSpacesShouldRejectWithIllegalArgument_INC0004() {
        UpdateIngredientRequest blankName = new UpdateIngredientRequest();
        blankName.setName("      ");

        when(ingredientRepository.findById(ingredientId)).thenReturn(Optional.of(coffeeBean));
        when(ingredientRepository.save(any(Ingredient.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThrows(IllegalArgumentException.class,
                () -> inventoryService.update(ingredientId, blankName));
    }

    @Test
    @Tag("known-defect")
    void adjustStockOverdraftMessageShouldIncludeCurrentBalance_INC0003() {
        when(ingredientRepository.findById(ingredientId)).thenReturn(Optional.of(coffeeBean));

        AdjustStockRequest overdraft = new AdjustStockRequest();
        overdraft.setType(AdjustStockRequest.AdjustType.SUBTRACT);
        overdraft.setAmount(new BigDecimal("10.01"));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> inventoryService.adjustStock(ingredientId, overdraft));

        assertThat(ex.getMessage()).contains("10");
    }

    @Test
    @Tag("known-defect")
    void createWithInactiveDuplicateNameShouldThrowBusinessErrorNotDataIntegrity_INC0005() {
        CreateIngredientRequest request = new CreateIngredientRequest();
        request.setName("Leche Deslactosada");
        request.setQuantity(new BigDecimal("5.00"));
        request.setUnit("L");
        request.setMinStock(new BigDecimal("1.00"));

        when(ingredientRepository.existsByNameAndActiveTrue("Leche Deslactosada")).thenReturn(false);
        when(ingredientRepository.save(any(Ingredient.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key violates unique constraint"));

        assertThrows(IllegalArgumentException.class, () -> inventoryService.create(request));
    }
}
