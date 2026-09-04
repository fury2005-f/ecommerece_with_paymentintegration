package com.ultimate.ecommerce.common;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class UlidTest {

    @Test
    void orderId_matchesEnvelopeRegex_and_is_sortable() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            ids.add(Ulid.orderId());
            Thread.sleep(2);
        }
        for (String id : ids) {
            assertThat(id).matches("^ord_[A-Za-z0-9]+$");
            assertThat(id).hasSize(30); // "ord_" + 26
        }
        List<String> sorted = new ArrayList<>(ids);
        sorted.sort(String::compareTo);
        assertThat(sorted).isEqualTo(ids);
    }
}
