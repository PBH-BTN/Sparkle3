package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.entity.CurrencyExchangeRate;
import com.ghostchu.btn.sparkle.mapper.CurrencyExchangeRateMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ExchangeRateServiceTest {
    @Test
    void convertsToCnyIndependentlyOfTheSettlementCurrency() throws Exception {
        var config = mock(DatabaseConfigService.class);
        var mapper = mock(CurrencyExchangeRateMapper.class);
        when(config.getRawValues(List.of(ExchangeRateService.BASE_CURRENCY_KEY)))
                .thenReturn(Map.of(ExchangeRateService.BASE_CURRENCY_KEY, "EUR"));
        when(mapper.selectList(any())).thenAnswer(invocation -> {
            var query = (com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<?>) invocation.getArgument(0);
            query.getSqlSegment();
            Map<String, Object> parameters = query.getParamNameValuePairs();
            assertEquals("USD", parameters.get("MPGENVAL2"));
            String target = (String) parameters.get("MPGENVAL1");
            BigDecimal rate = switch (target) {
                case "CNY" -> new BigDecimal("7");
                case "EUR" -> new BigDecimal("0.9");
                default -> throw new AssertionError("Unexpected target: " + target);
            };
            return List.of(new CurrencyExchangeRate().setRateToBase(rate).setFetchedAt(OffsetDateTime.now()));
        });
        var service = new ExchangeRateService(mapper, mock(ExchangeRateCacheWriter.class),
                new ObjectMapper(), config, new MockEnvironment());
        assertEquals(new BigDecimal("70.00"), service.convert(BigDecimal.TEN, "USD", "CNY"));
        assertEquals(new BigDecimal("9.00"), service.convert(BigDecimal.TEN, "USD"));
        assertEquals(new BigDecimal("10.00"), service.convert(BigDecimal.TEN, "CNY", "CNY"));
    }
}
