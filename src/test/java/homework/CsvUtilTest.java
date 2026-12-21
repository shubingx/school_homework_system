package homework;

import homework.server.repository.CsvUtil;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CsvUtilTest {
    @Test
    void roundTripWithSpecialCharacters() {
        String line = CsvUtil.join("A001", "標題,有逗號", "說\"引號\"", "第一行\n第二行", "");
        List<String> back = CsvUtil.parse(line);
        assertEquals(Arrays.asList("A001", "標題,有逗號", "說\"引號\"", "第一行\n第二行", ""), back);
    }

    @Test
    void unclosedQuoteReturnsNull() {
        assertNull(CsvUtil.parse("A001,\"未結束"));
    }
}
