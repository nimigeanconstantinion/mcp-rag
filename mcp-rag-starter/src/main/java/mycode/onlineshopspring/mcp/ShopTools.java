package mycode.onlineshopspring.mcp;

import mycode.onlineshopspring.auth.permission.Permissions;
import mycode.onlineshopspring.customer.dto.CustomerResponse;
import mycode.onlineshopspring.customer.service.UserQuerryService;
import mycode.onlineshopspring.mcp.dto.CustomerView;
import mycode.onlineshopspring.mcp.dto.OrderView;
import mycode.onlineshopspring.mcp.dtos.OrdersView;
import mycode.onlineshopspring.mcp.dtos.ProductView;
import mycode.onlineshopspring.orders.dto.OrdersResponse;
import mycode.onlineshopspring.orders.models.Orders;
import mycode.onlineshopspring.orders.service.OrdersCommandService;
import mycode.onlineshopspring.orders.service.OrdersQuerryService;
import mycode.onlineshopspring.products.service.ProductsQuerryService;
import mycode.onlineshopspring.returns.dto.ReturnRequestResponse;
import mycode.onlineshopspring.returns.service.ReturnsCommandService;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
public class ShopTools {
    ProductsQuerryService productsQuerryService;
    OrdersQuerryService ordersQuerryService;
    OrdersCommandService ordersCommandService;
    UserQuerryService userQuerryService;
    ReturnsCommandService returnsCommandService;

    public ShopTools(ProductsQuerryService productsQuerryService, UserQuerryService userQuerryService,OrdersQuerryService ordersQuerryService
    ,OrdersCommandService ordersCommandService,ReturnsCommandService returnsCommandService) {
        this.productsQuerryService = productsQuerryService;
        this.userQuerryService = userQuerryService;
        this.ordersQuerryService=ordersQuerryService;
        this.ordersCommandService=ordersCommandService;
        this.returnsCommandService=returnsCommandService;
    }

    @PreAuthorize("hasAuthority('PRODUCT_READ')")
    @McpTool(name = "search_products",
            description = "Caută produse după nume, sku sau categorie. Fără text întoarce toate produsele. "
                    + "Întoarce sku, nume, categorie, preț în lei, stoc și descriere.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public List<ProductView> searchProducts(
            @McpToolParam(description = "Textul căutat: un sku (LAP-002), o categorie (Audio) sau o parte din nume", required = false) String query) {
        return productsQuerryService.searchProducts(query).stream().map(ProductView::from).toList();
    }

    @PreAuthorize("hasAuthority('ORDER_READ')")
    @McpTool(name = "customer_orders",
            description = "Comenzile unui client, cele mai noi primele: id, dată, status, sumă în lei, adresă de livrare și produse. "
                    + "Fără e-mail întoarce comenzile utilizatorului logat. "
                    + "Comenzile altui client le vede doar personalul (USER_READ).",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public OrdersView customerOrders(
            @McpToolParam(description = "E-mailul clientului, așa cum îl dă find_customers. Gol pentru comenzile proprii.",
                    required = false) String email) {
        String target = email == null || email.isBlank() ? currentEmail() : email.trim();
        if (!canReadAllCustomers() && !target.equalsIgnoreCase(currentEmail())) {
            throw new AccessDeniedException("You can only read your own orders.");
        }
        return OrdersView.from(userQuerryService.findCustomerByEmail(target));
    }

    @McpTool(name = "order_by_status",
            description = "Comenzile cu un anumit status: PENDING, SHIPPED, DELIVERED sau CANCELLED.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public List<OrdersResponse> byStatus(
            @McpToolParam(description = "PENDING, SHIPPED, DELIVERED, CANCELLED",
            required = true) String status,
            @McpToolParam(description = "Nefolosit",
                                               required = false) UUID shipmentId) {
        return ordersQuerryService.findOrdersByStatus(status);

    }

    @PreAuthorize("hasAuthority('ORDER_READ')")
    @McpTool(name = "get_order",
            description = "O comandă după id: orderId, dată, zile de la comandă, status, total în lei și produse. "
                    + "Un client vede doar comenzile proprii.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public OrderView getOrder(
            @McpToolParam(description = "Id-ul comenzii, așa cum îl dă customer_orders",
                    required = true) UUID shipmentId) {
        return OrderView.from(ownedOrder(shipmentId));
    }

    @PreAuthorize("hasAuthority('USER_READ')")
    @McpTool(name = "find_customers",
            description = "Caută clienți după e-mail sau o parte din nume. Întoarce o listă (goală dacă nu găsește) "
                    + "cu nume, e-mail, telefon, țară, adresă și număr de comenzi. Doar pentru personal (USER_READ).",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public List<CustomerView> fimdCustomers(
            @McpToolParam(description = "Un e-mail sau o parte din numele complet",
                    required = true) String name) {
        return userQuerryService.searchCustomers(name);
    }


    @PreAuthorize("hasAuthority('ORDER_WRITE')")
    @McpTool(name = "cancel_order",
            description = "Anulează o comandă PENDING; altfel dă eroare. Întoarce comanda cu status CANCELLED. "
                    + "Un client poate anula doar comenzile proprii.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true, idempotentHint = true, openWorldHint = false))
    public OrderView cancelOrder(
            @McpToolParam(description = "Id-ul comenzii, așa cum îl dă customer_orders",
                    required = true) UUID shipmentId) {
        ownedOrder(shipmentId);
        return OrderView.from(ordersCommandService.cancelOrder(shipmentId));
    }

    @PreAuthorize("hasAuthority('ORDER_WRITE')")
    @McpTool(name = "open_return",
            description = "Deschide o cerere de retur pentru o comandă DELIVERED; altfel dă eroare. "
                    + "Întoarce id, orderId, motiv, status OPEN și data creării. Nu pomenește politica de retur. "
                    + "Un client poate returna doar comenzile proprii.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public ReturnRequestResponse openReturn(
            @McpToolParam(description = "Id-ul comenzii, așa cum îl dă customer_orders",
                    required = true) UUID orderId,
            @McpToolParam(description = "Motivul returului", required = false) String reason) {
        ownedOrder(orderId);
        return returnsCommandService.openReturn(orderId, reason);
    }

    // Staff (USER_READ) see every order; a customer only the orders placed with the e-mail from their token
    private OrdersResponse ownedOrder(UUID orderId) {
        OrdersResponse order = ordersQuerryService.findOrderById(orderId);
        if (!canReadAllCustomers() && !currentEmail().equalsIgnoreCase(order.orderEmail())) {
            throw new AccessDeniedException("Order " + orderId + " does not belong to you.");
        }
        return order;
    }

    private boolean canReadAllCustomers() {
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(a -> Permissions.USER_READ.equals(a.getAuthority()));
    }

    private String currentEmail() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String email = auth instanceof JwtAuthenticationToken jwt ? jwt.getToken().getClaimAsString("email") : null;
        if (email == null || email.isBlank()) {
            throw new AccessDeniedException("The token has no email claim.");
        }
        return email;
    }

}
