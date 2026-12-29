package com.barsege.orderservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.validation.constraints.*;

@Embeddable
public record DeliveryAddress(
        @NotBlank @Size(max = 60) String firstName,
        @NotBlank @Size(max = 60) String lastName,
        @NotBlank @Email @Size(max = 120) String email,
        @NotNull @Pattern(regexp = "5[0-9]{9}") String phone,
        @NotBlank @Size(max = 64) String city,
        @NotBlank @Size(max = 64) String district,
        @NotNull @Pattern(regexp = "[0-9]{5}") String postalCode,
        @NotBlank @Size(min = 10, max = 400) @Column(length = 400) String street
) {}
