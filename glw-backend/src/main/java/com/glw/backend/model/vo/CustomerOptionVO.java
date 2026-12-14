package com.glw.backend.model.vo;

public record CustomerOptionVO(Long id, String name, String shortName, String productBackground,
                               String address, String deliveryAddresses, String contact,
                               String contactPhone, String contacts, String landline,
                               String settleType, Integer version, String category) {}
