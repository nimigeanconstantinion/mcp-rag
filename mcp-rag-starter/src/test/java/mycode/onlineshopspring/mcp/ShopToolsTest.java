package mycode.onlineshopspring.mcp;

import mycode.onlineshopspring.customer.dto.CustomerResponse;
import mycode.onlineshopspring.customer.service.UserQuerryService;
import mycode.onlineshopspring.orders.dto.OrdersResponse;
import mycode.onlineshopspring.orders.service.OrdersCommandService;
import mycode.onlineshopspring.orders.service.OrdersQuerryService;
import mycode.onlineshopspring.products.service.ProductsQuerryService;
import mycode.onlineshopspring.returns.service.ReturnsCommandService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShopToolsTest {

    @Mock
    private ProductsQuerryService productsQuerryService;

    @Mock
    private UserQuerryService userQuerryService;

    @Mock
    private OrdersQuerryService ordersQuerryService;

    @Mock
    private OrdersCommandService ordersCommandService;

    @Mock
    private ReturnsCommandService returnsCommandService;

    private ShopTools tools;

    @BeforeEach
    void setUp() {
        tools = new ShopTools(productsQuerryService, userQuerryService, ordersQuerryService,
                ordersCommandService, returnsCommandService);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void customerCannotReadSomeoneElsesOrder() {
        // Arrange
        loginAs("ana.pop@example.com", "ORDER_READ");
        UUID orderId = UUID.randomUUID();
        when(ordersQuerryService.findOrderById(orderId)).thenReturn(order(orderId, "mihai.ionescu@example.com"));

        // Act
        AccessDeniedException ex = assertThrows(AccessDeniedException.class, () -> tools.getOrder(orderId));

        // Assert
        assertEquals("Order " + orderId + " does not belong to you.", ex.getMessage());
    }

    @Test
    void customerCannotCancelSomeoneElsesOrder() {
        // Arrange
        loginAs("ana.pop@example.com", "ORDER_WRITE");
        UUID orderId = UUID.randomUUID();
        when(ordersQuerryService.findOrderById(orderId)).thenReturn(order(orderId, "mihai.ionescu@example.com"));

        // Act
        assertThrows(AccessDeniedException.class, () -> tools.cancelOrder(orderId));

        // Assert
        verify(ordersCommandService, never()).cancelOrder(any());
    }

    @Test
    void customerCannotOpenReturnOnSomeoneElsesOrder() {
        // Arrange
        loginAs("ana.pop@example.com", "ORDER_WRITE");
        UUID orderId = UUID.randomUUID();
        when(ordersQuerryService.findOrderById(orderId)).thenReturn(order(orderId, "mihai.ionescu@example.com"));

        // Act
        assertThrows(AccessDeniedException.class, () -> tools.openReturn(orderId, "Wrong size"));

        // Assert
        verify(returnsCommandService, never()).openReturn(any(), any());
    }

    @Test
    void customerReadsOwnOrder() {
        // Arrange
        loginAs("Ana.Pop@example.com", "ORDER_READ");
        UUID orderId = UUID.randomUUID();
        when(ordersQuerryService.findOrderById(orderId)).thenReturn(order(orderId, "ana.pop@example.com"));

        // Act
        var view = tools.getOrder(orderId);

        // Assert
        assertEquals(orderId, view.orderId());
    }

    @Test
    void staffReadsAnyOrder() {
        // Arrange
        loginAs("admin@example.com", "ORDER_READ", "USER_READ");
        UUID orderId = UUID.randomUUID();
        when(ordersQuerryService.findOrderById(orderId)).thenReturn(order(orderId, "mihai.ionescu@example.com"));

        // Act
        var view = tools.getOrder(orderId);

        // Assert
        assertEquals(orderId, view.orderId());
    }

    @Test
    void customerCannotListSomeoneElsesOrders() {
        // Arrange
        loginAs("ana.pop@example.com", "ORDER_READ");

        // Act
        AccessDeniedException ex = assertThrows(AccessDeniedException.class,
                () -> tools.customerOrders("mihai.ionescu@example.com"));

        // Assert
        assertEquals("You can only read your own orders.", ex.getMessage());
        verify(userQuerryService, never()).findCustomerByEmail(any());
    }

    @Test
    void emptyEmailListsOwnOrders() {
        // Arrange
        loginAs("ana.pop@example.com", "ORDER_READ");
        when(userQuerryService.findCustomerByEmail("ana.pop@example.com")).thenReturn(new CustomerResponse(
                UUID.randomUUID(), "ana.pop@example.com", "Ana Pop", null, null, "RO", null, Set.of()));

        // Act
        var view = tools.customerOrders(" ");

        // Assert
        assertEquals("ana.pop@example.com", view.customerEmail());
    }

    private void loginAs(String email, String... authorities) {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("email", email)
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, AuthorityUtils.createAuthorityList(authorities)));
    }

    private OrdersResponse order(UUID id, String email) {
        return new OrdersResponse(id, 100, "Shipping", "Address", email, LocalDate.now(), "PENDING", Set.of());
    }
}
