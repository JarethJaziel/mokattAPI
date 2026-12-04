package com.mokatta.mokatta_api.orders;

import com.mokatta.mokatta_api.orders.dtos.CreateOrderRequest;
import com.mokatta.mokatta_api.orders.dtos.OrderItemRequest;
import com.mokatta.mokatta_api.orders.dtos.OrderResponse;
import com.mokatta.mokatta_api.products.Product;
import com.mokatta.mokatta_api.products.ProductRepository;
import com.mokatta.mokatta_api.users.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private OrderService orderService;

    private User operator;
    private Product latte;
    private Product brownie;

    @BeforeEach
    void setUp() {
        operator = User.builder()
                .id(UUID.randomUUID())
                .name("QA Operador")
                .email("qa@mokatta.com")
                .password("encoded")
                .active(true)
                .build();

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(operator, null, operator.getAuthorities()));

        latte = Product.builder()
                .id(UUID.randomUUID())
                .name("Latte Vainilla")
                .price(new BigDecimal("65.50"))
                .active(true)
                .available(true)
                .build();

        brownie = Product.builder()
                .id(UUID.randomUUID())
                .name("Brownie Cacao")
                .price(new BigDecimal("45.00"))
                .active(true)
                .available(true)
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createOrderCalculatesSubtotalAndTotalAcrossMultipleItems() {
        OrderItemRequest item1 = new OrderItemRequest();
        item1.setProductId(latte.getId());
        item1.setQuantity(2);

        OrderItemRequest item2 = new OrderItemRequest();
        item2.setProductId(brownie.getId());
        item2.setQuantity(3);

        CreateOrderRequest request = new CreateOrderRequest();
        request.setPaymentMethod(PaymentMethod.CASH);
        request.setNotes("Sin azucar");
        request.setItems(List.of(item1, item2));

        when(productRepository.findById(latte.getId())).thenReturn(Optional.of(latte));
        when(productRepository.findById(brownie.getId())).thenReturn(Optional.of(brownie));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> {
            Order saved = inv.getArgument(0);
            saved.setId(UUID.randomUUID());
            saved.setCreatedAt(LocalDateTime.now());
            saved.getItems().forEach(oi -> oi.setId(UUID.randomUUID()));
            return saved;
        });

        OrderResponse response = orderService.createOrder(request);

        assertThat(response.paymentMethod()).isEqualTo("CASH");
        assertThat(response.userEmail()).isEqualTo("qa@mokatta.com");
        assertThat(response.subtotal()).isEqualByComparingTo("266.00");
        assertThat(response.total()).isEqualByComparingTo("266.00");
        assertThat(response.items()).hasSize(2);
    }

    @Test
    void createOrderRejectsMissingOrUnavailableProductWith400() {
        UUID missingId = UUID.randomUUID();
        OrderItemRequest missingItem = new OrderItemRequest();
        missingItem.setProductId(missingId);
        missingItem.setQuantity(1);

        CreateOrderRequest missingReq = new CreateOrderRequest();
        missingReq.setPaymentMethod(PaymentMethod.CARD);
        missingReq.setItems(List.of(missingItem));

        when(productRepository.findById(missingId)).thenReturn(Optional.empty());
        ResponseStatusException notFoundEx = assertThrows(ResponseStatusException.class,
                () -> orderService.createOrder(missingReq));
        assertThat(notFoundEx.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        latte.setAvailable(false);
        OrderItemRequest unavailableItem = new OrderItemRequest();
        unavailableItem.setProductId(latte.getId());
        unavailableItem.setQuantity(1);
        CreateOrderRequest unavailableReq = new CreateOrderRequest();
        unavailableReq.setPaymentMethod(PaymentMethod.CASH);
        unavailableReq.setItems(List.of(unavailableItem));

        when(productRepository.findById(latte.getId())).thenReturn(Optional.of(latte));
        ResponseStatusException unavailEx = assertThrows(ResponseStatusException.class,
                () -> orderService.createOrder(unavailableReq));
        assertThat(unavailEx.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void findByIdThrows404WhenOrderDoesNotExist() {
        UUID missingOrderId = UUID.randomUUID();
        when(orderRepository.findById(missingOrderId)).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> orderService.findById(missingOrderId));
        assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
