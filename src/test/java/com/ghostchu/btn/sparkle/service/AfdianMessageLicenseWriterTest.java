package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.entity.MemberTransaction;
import com.ghostchu.btn.sparkle.entity.PbhLicense;
import com.ghostchu.btn.sparkle.mapper.AfdianMessageLicenseMapper;
import org.junit.jupiter.api.Test;
import java.time.OffsetDateTime;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AfdianMessageLicenseWriterTest {
    private final AfdianMessageLicenseMapper mapper = mock(AfdianMessageLicenseMapper.class);
    private final ExchangeRateService exchangeRates = mock(ExchangeRateService.class);
    private final AfdianMessageLicenseWriter writer = new AfdianMessageLicenseWriter(mapper, exchangeRates);

    @Test
    void repeatedScansSkipExistingLicenseWithoutConsumingAgain() throws Exception {
        when(mapper.existing("key")).thenReturn(existing());
        when(mapper.matchStatus(1L)).thenReturn("EXACT");
        assertEquals("DUPLICATE", writer.register("user", "2", decoded(""), 42L));
        assertEquals("DUPLICATE", writer.register("user", "3", decoded(""), 42L));
        verify(mapper, never()).insert(any(), anyString(), anyString(), anyString(), any());
        verify(mapper, never()).match(anyLong(), anyString(), anyString(), any(), anyString());
    }

    @Test
    void rescansNeverRestoreDeletedOrReturnedHistoricalLicenses() throws Exception {
        when(mapper.existing("key")).thenReturn(existing().setDeletedAt(OffsetDateTime.now()),
                existing().setSlotReturned(true));
        assertEquals("DUPLICATE", writer.register("user", "2", decoded(""), 42L));
        assertEquals("DUPLICATE", writer.register("user", "3", decoded(""), 42L));
        verify(mapper, never()).insert(any(), anyString(), anyString(), anyString(), any());
        verify(mapper, never()).matchFromMessage(anyLong(), anyString(), anyString(), any(), any(), any(), anyString());
    }

    @Test
    void retriesUnmatchedLicenseWhenOrderLaterAppears() throws Exception {
        when(mapper.existing("key")).thenReturn(existing());
        when(mapper.matchStatus(1L)).thenReturn("UNMATCHED");
        when(mapper.exact("user", "order-1")).thenReturn(order());
        assertEquals("RECONCILED", writer.register("user", "2", decoded(",\"paymentOrderId\":\"order-1\""), 42L));
        verify(mapper).matchFromMessage(1L, "PRODUCT", "order-1", "sku", java.math.BigDecimal.ZERO, "USD", "EXACT");
        verify(mapper, never()).insert(any(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void refusesToMoveLicenseBetweenAccounts() throws Exception {
        when(mapper.existing("key")).thenReturn(existing());
        assertEquals("CONFLICT", writer.register("different-user", "2", decoded(""), 42L));
        verify(mapper, never()).insert(any(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void registersUnboundHistoricalLicenseAndLeavesAmbiguousMatchesPending() throws Exception {
        when(mapper.candidates(eq("user"), any())).thenReturn(List.of(order(), order()));
        when(mapper.insert(any(), anyString(), anyString(), anyString(), any())).thenReturn(1);
        assertEquals("UNMATCHED", writer.register("user", "2", decoded(""), 42L));
        verify(mapper).insert(argThat(l -> l.getBtnUserId() == null && l.getLicenseKey().equals("key")),
                matches("[0-9a-f]{64}"), eq("2"), eq("UNMATCHED"), eq(42L));
    }

    @Test
    void matchesV1OnlyWhenOneNearbyTransactionExists() throws Exception {
        when(mapper.candidates(eq("user"), any())).thenReturn(List.of(order()));
        when(mapper.insert(any(), anyString(), anyString(), anyString(), any())).thenReturn(1);
        assertEquals("IMPORTED", writer.register("user", "2", decoded(""), 42L));
        verify(mapper).insert(argThat(l -> l.getSourceOrderNo().equals("order-1") && l.getSourceType().equals("PRODUCT")),
                anyString(), eq("2"), eq("HEURISTIC"), eq(42L));
    }

    private PbhLicense existing() {
        return new PbhLicense().setId(1L).setProvider("AFDIAN").setExternalUserId("user");
    }

    @Test
    void receiptMatchesPreviouslyImportedV1EvenBeforeLocalOrderSync() throws Exception {
        when(mapper.existing("key")).thenReturn(existing());
        when(mapper.matchStatus(1L)).thenReturn("UNMATCHED");
        var amount = new java.math.BigDecimal("68.00");
        when(exchangeRates.baseCurrency()).thenReturn("USD");
        when(exchangeRates.convert(amount, "CNY", "USD")).thenReturn(amount);
        var receipt = new AfdianMessageReceipt("card-order", "PRODUCT", "card-sku", amount);
        assertEquals("RECONCILED", writer.register("user", "2", decoded(""), 42L, receipt));
        verify(mapper).matchFromMessage(1L, "PRODUCT", "card-order", "card-sku", amount, "USD", "MESSAGE_CARD");
        verify(mapper, never()).insert(any(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void receiptCanCorrectPreviousTimeBasedHeuristicButNotManualMatching() throws Exception {
        when(mapper.existing("key")).thenReturn(existing());
        when(mapper.matchStatus(1L)).thenReturn("HEURISTIC", "MANUAL");
        var amount = new java.math.BigDecimal("50.00");
        when(exchangeRates.baseCurrency()).thenReturn("USD");
        when(exchangeRates.convert(amount, "CNY", "USD")).thenReturn(amount);
        var receipt = new AfdianMessageReceipt("original-order", "DONATION", "plan", amount);
        assertEquals("RECONCILED", writer.register("user", "2", decoded(""), 42L, receipt));
        assertEquals("DUPLICATE", writer.register("user", "2", decoded(""), 42L, receipt));
        verify(mapper, times(1)).matchFromMessage(1L, "DONATION", "original-order", "plan", amount, "USD", "MESSAGE_CARD");
    }

    @Test
    void explicitLicenseOrderDoesNotGetReplacedWithAnUnrelatedNearbyCard() throws Exception {
        when(mapper.existing("key")).thenReturn(existing());
        when(mapper.matchStatus(1L)).thenReturn("UNMATCHED");
        var receipt = new AfdianMessageReceipt("different-order", "PRODUCT", "sku", java.math.BigDecimal.TEN);
        assertEquals("UNMATCHED", writer.register("user", "2", decoded(",\"paymentOrderId\":\"signed-order\""), 42L, receipt));
        verifyNoInteractions(exchangeRates);
        verify(mapper, never()).matchFromMessage(anyLong(), anyString(), anyString(), any(), any(), any(), anyString());
    }

    @Test
    void manualMatchingRejectsOrderFromAnotherAccount() {
        var licenseId = java.util.UUID.randomUUID();
        when(mapper.pendingById(licenseId)).thenReturn(existing());
        assertThrows(com.ghostchu.btn.sparkle.exception.BusinessException.class,
                () -> writer.resolve(new com.ghostchu.btn.sparkle.controller.admin.dto.AfdianMessageImportModels.MatchRequest(licenseId, "other-order"), 42L));
        verify(mapper).exact("user", "other-order");
        verify(mapper, never()).match(anyLong(), anyString(), anyString(), any(), anyString());
    }

    private MemberTransaction order() {
        return new MemberTransaction().setExternalTransactionId("order-1").setTransactionType("PRODUCT").setSku("sku").setBaseCurrency("USD");
    }

    private PbhLicenseDecoder.Decoded decoded(String extra) throws Exception {
        var now = OffsetDateTime.now();
        return new PbhLicenseDecoder.Decoded("key", new ObjectMapper().readTree(PbhLicenseDecoderTest.payload(extra)), now, now, now.plusYears(100));
    }
}
