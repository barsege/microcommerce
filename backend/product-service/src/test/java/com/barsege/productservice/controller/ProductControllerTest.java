package com.barsege.productservice.controller;

import com.barsege.productservice.dto.response.ProductResponse;
import com.barsege.productservice.config.ProductSecurityConfig;
import com.barsege.productservice.service.ProductService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ProductController.class)
@Import(ProductSecurityConfig.class)
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductService productService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldListProducts() throws Exception {
        when(productService.getProducts(any())).thenReturn(new PageImpl<>(
                List.of(response()),
                PageRequest.of(0, 10),
                1
        ));

        mockMvc.perform(get("/api/products?page=0&size=10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Keyboard"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void shouldGetProductById() throws Exception {
        when(productService.getProductById(1L)).thenReturn(response());

        mockMvc.perform(get("/api/products/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.availableStock").value(8));
    }

    @Test
    void shouldRequireAdminForProductWrites() throws Exception {
        mockToken("member", "USER");
        mockMvc.perform(post("/api/products").header("Authorization", "Bearer member"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/products/1").header("Authorization", "Bearer member"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/products/1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldAllowAdminToUpdatePriceAndValidateStock() throws Exception {
        mockToken("admin", "ADMIN");
        when(productService.updateProduct(any(), any())).thenReturn(response());

        mockMvc.perform(patch("/api/products/1")
                        .header("Authorization", "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"price\":100}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.price").value(100));
        mockMvc.perform(patch("/api/products/1")
                        .header("Authorization", "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"stock\":-1,\"expectedStock\":10}"))
                .andExpect(status().isBadRequest());
    }

    private void mockToken(String token, String role) {
        when(jwtDecoder.decode(token)).thenReturn(Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .subject(token)
                .claim("realm_access", Map.of("roles", List.of(role)))
                .build());
    }

    private ProductResponse response() {
        return new ProductResponse(
                1L,
                "Keyboard",
                "Mechanical",
                BigDecimal.valueOf(100),
                10,
                2,
                8,
                "Accessories",
                "image"
        );
    }
}
