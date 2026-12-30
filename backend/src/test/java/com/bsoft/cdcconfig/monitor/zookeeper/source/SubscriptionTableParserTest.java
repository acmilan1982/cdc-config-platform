package com.bsoft.cdcconfig.monitor.zookeeper.source;

import com.bsoft.cdcconfig.monitor.zookeeper.vo.SourceModificationErrorVO;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubscriptionTableParserTest {

    private static SourceTaskInput.SubscriptionInput sub(String id, String table) {
        return new SourceTaskInput.SubscriptionInput(id, table);
    }

    @Test
    void shouldAcceptValidListTrimSpacesSkipEmptyAndDedupeExactCase() {
        List<SourceTaskInput.SubscriptionInput> subs = Arrays.asList(
                sub("SUB1", " S1.HIS.A,, S1.HIS.B, "),
                sub("SUB2", "S1.HIS.A, S1.EMR.A,S1.his.a,S1.EMR.A"));

        SubscriptionTableParser.ParseOutcome outcome = SubscriptionTableParser.parse("S1", subs);

        assertFalse(outcome.hasErrors());
        assertTrue(outcome.getErrors().isEmpty());
        assertEquals(4, outcome.getPairs().size());
        assertEquals("HIS", outcome.getPairs().get(0).getSchema());
        assertEquals("A", outcome.getPairs().get(0).getTable());
        assertEquals("HIS", outcome.getPairs().get(1).getSchema());
        assertEquals("B", outcome.getPairs().get(1).getTable());
        assertEquals("EMR", outcome.getPairs().get(2).getSchema());
        assertEquals("A", outcome.getPairs().get(2).getTable());
        assertEquals("his", outcome.getPairs().get(3).getSchema());
        assertEquals("a", outcome.getPairs().get(3).getTable());
    }

    @Test
    void shouldTrimSchemaAndTableWhitespace() {
        SubscriptionTableParser.ParseOutcome outcome = SubscriptionTableParser.parse("S1",
                Collections.singletonList(sub("SUB1", " S1 . HIS . PATIENT ")));

        assertFalse(outcome.hasErrors());
        assertEquals(1, outcome.getPairs().size());
        assertEquals("HIS", outcome.getPairs().get(0).getSchema());
        assertEquals("PATIENT", outcome.getPairs().get(0).getTable());
    }

    @Test
    void shouldReportE24ForNullBlankWhitespaceAndCommaOnlyLists() {
        List<SourceTaskInput.SubscriptionInput> subs = Arrays.asList(
                sub("SUB4", ", , "),
                sub("SUB2", ""),
                sub("SUB1", null),
                sub("SUB3", "   "));

        SubscriptionTableParser.ParseOutcome outcome = SubscriptionTableParser.parse("S1", subs);

        assertTrue(outcome.hasErrors());
        assertTrue(outcome.getPairs().isEmpty());
        assertEquals(4, outcome.getErrors().size());
        String[] expectedIds = {"SUB1", "SUB2", "SUB3", "SUB4"};
        for (int i = 0; i < expectedIds.length; i++) {
            SourceModificationErrorVO error = outcome.getErrors().get(i);
            assertEquals(expectedIds[i], error.getSubscriptionId());
            assertEquals("S1", error.getSourceId());
            assertEquals("DATA_SOURCE_TABLE", error.getField());
            assertNull(error.getPosition());
            assertEquals("E24", error.getCode());
            assertEquals("", error.getExcerpt());
            assertEquals("订阅表清单为空", error.getReason());
        }
    }

    @Test
    void shouldReportE27AtOriginalPositionWithMaskedExcerpt() {
        SubscriptionTableParser.ParseOutcome outcome = SubscriptionTableParser.parse("S1",
                Collections.singletonList(sub("SUB1", "S1.HIS.A,,S1.INVALID")));

        assertTrue(outcome.hasErrors());
        assertTrue(outcome.getPairs().isEmpty());
        assertEquals(1, outcome.getErrors().size());
        SourceModificationErrorVO error = outcome.getErrors().get(0);
        assertEquals("SUB1", error.getSubscriptionId());
        assertEquals(Integer.valueOf(3), error.getPosition());
        assertEquals("E27", error.getCode());
        assertEquals("S1.***", error.getExcerpt());
        assertEquals("源表格式错误，应为源库ID.Schema.表名", error.getReason());
    }

    @Test
    void shouldReportE27ForFourSegmentItem() {
        SubscriptionTableParser.ParseOutcome outcome = SubscriptionTableParser.parse("S1",
                Collections.singletonList(sub("SUB1", "S1.HIS.A.EXTRA")));

        assertTrue(outcome.hasErrors());
        assertEquals(1, outcome.getErrors().size());
        assertEquals(Integer.valueOf(1), outcome.getErrors().get(0).getPosition());
        assertEquals("E27", outcome.getErrors().get(0).getCode());
        assertEquals("S1.***.***.***", outcome.getErrors().get(0).getExcerpt());
    }

    @Test
    void shouldReportE28ForPrefixMismatchCaseSensitive() {
        SubscriptionTableParser.ParseOutcome outcome = SubscriptionTableParser.parse("S1",
                Arrays.asList(sub("SUB1", "S2.HIS.A"), sub("SUB2", "s1.HIS.A")));

        assertTrue(outcome.hasErrors());
        assertEquals(2, outcome.getErrors().size());
        SourceModificationErrorVO first = outcome.getErrors().get(0);
        assertEquals("SUB1", first.getSubscriptionId());
        assertEquals(Integer.valueOf(1), first.getPosition());
        assertEquals("E28", first.getCode());
        assertEquals("***.***.***", first.getExcerpt());
        assertEquals("表项前缀与源库 ID 不匹配", first.getReason());
        SourceModificationErrorVO second = outcome.getErrors().get(1);
        assertEquals("SUB2", second.getSubscriptionId());
        assertEquals("E28", second.getCode());
        assertEquals("***.***.***", second.getExcerpt());
    }

    @Test
    void shouldReportE29ForMissingSchemaAndTable() {
        SubscriptionTableParser.ParseOutcome outcome = SubscriptionTableParser.parse("S1",
                Collections.singletonList(sub("SUB1", "S1..A,S1.HIS.,S1..")));

        assertTrue(outcome.hasErrors());
        assertTrue(outcome.getPairs().isEmpty());
        assertEquals(3, outcome.getErrors().size());

        SourceModificationErrorVO missingSchema = outcome.getErrors().get(0);
        assertEquals(Integer.valueOf(1), missingSchema.getPosition());
        assertEquals("E29", missingSchema.getCode());
        assertEquals("S1..***", missingSchema.getExcerpt());
        assertEquals("缺少 Schema", missingSchema.getReason());

        SourceModificationErrorVO missingTable = outcome.getErrors().get(1);
        assertEquals(Integer.valueOf(2), missingTable.getPosition());
        assertEquals("E29", missingTable.getCode());
        assertEquals("S1.***.", missingTable.getExcerpt());
        assertEquals("缺少表名", missingTable.getReason());

        SourceModificationErrorVO missingBoth = outcome.getErrors().get(2);
        assertEquals(Integer.valueOf(3), missingBoth.getPosition());
        assertEquals("E29", missingBoth.getCode());
        assertEquals("S1..", missingBoth.getExcerpt());
        assertEquals("缺少 Schema 和表名", missingBoth.getReason());
    }

    @Test
    void shouldReportE29WhenBothSegmentsWhitespace() {
        SubscriptionTableParser.ParseOutcome outcome = SubscriptionTableParser.parse("S1",
                Collections.singletonList(sub("SUB1", "S1. . ")));

        assertTrue(outcome.hasErrors());
        SourceModificationErrorVO error = outcome.getErrors().get(0);
        assertEquals("E29", error.getCode());
        assertEquals("缺少 Schema 和表名", error.getReason());
    }

    @Test
    void shouldCollectAllErrorsAcrossRecordsSortedByIdAndPositionAndDiscardValidPairs() {
        List<SourceTaskInput.SubscriptionInput> subs = Arrays.asList(
                sub("SUB2", "S2.A.B,S1..X"),
                sub("SUB1", "BAD,S1..Y,S1.HIS.OK,S1..Z"),
                sub("SUB3", "S1.HIS.VALID"));

        SubscriptionTableParser.ParseOutcome outcome = SubscriptionTableParser.parse("S1", subs);

        assertTrue(outcome.hasErrors());
        assertTrue(outcome.getPairs().isEmpty());
        assertEquals(5, outcome.getErrors().size());
        String[] expectedIds = {"SUB1", "SUB1", "SUB1", "SUB2", "SUB2"};
        Integer[] expectedPositions = {1, 2, 4, 1, 2};
        String[] expectedCodes = {"E27", "E29", "E29", "E28", "E29"};
        for (int i = 0; i < expectedIds.length; i++) {
            SourceModificationErrorVO error = outcome.getErrors().get(i);
            assertEquals(expectedIds[i], error.getSubscriptionId(), "index " + i);
            assertEquals(expectedPositions[i], error.getPosition(), "index " + i);
            assertEquals(expectedCodes[i], error.getCode(), "index " + i);
            assertEquals("DATA_SOURCE_TABLE", error.getField());
        }
    }

    @Test
    void shouldSkipEmptySegmentsButKeepOriginalPositions() {
        SubscriptionTableParser.ParseOutcome outcome = SubscriptionTableParser.parse("S1",
                Collections.singletonList(sub("SUB1", ", ,S1..BAD, ,BAD2,")));

        assertTrue(outcome.hasErrors());
        assertEquals(2, outcome.getErrors().size());
        assertEquals(Integer.valueOf(3), outcome.getErrors().get(0).getPosition());
        assertEquals("E29", outcome.getErrors().get(0).getCode());
        assertEquals(Integer.valueOf(5), outcome.getErrors().get(1).getPosition());
        assertEquals("E27", outcome.getErrors().get(1).getCode());
    }

    @Test
    void shouldHandle149ValidAnd1InvalidTableEntries() {
        StringBuilder table = new StringBuilder();
        for (int i = 1; i <= 149; i++) {
            if (table.length() > 0) {
                table.append(',');
            }
            table.append("S1.SCH.T").append(i);
        }
        table.append(",S1..BAD");

        SubscriptionTableParser.ParseOutcome outcome = SubscriptionTableParser.parse("S1",
                Collections.singletonList(sub("SUB1", table.toString())));

        assertTrue(outcome.hasErrors());
        assertTrue(outcome.getPairs().isEmpty());
        assertEquals(1, outcome.getErrors().size());
        SourceModificationErrorVO error = outcome.getErrors().get(0);
        assertEquals(Integer.valueOf(150), error.getPosition());
        assertEquals("E29", error.getCode());
        assertEquals("缺少 Schema", error.getReason());
        assertEquals("S1..***", error.getExcerpt());
    }

    @Test
    void shouldDedupe150ValidPairsKeptSeparateAcrossSchemas() {
        StringBuilder table = new StringBuilder();
        for (int i = 1; i <= 150; i++) {
            if (table.length() > 0) {
                table.append(',');
            }
            table.append("S1.SCH.T").append(i);
        }
        table.append(",S1.OTHER.T1,S1.SCH.T1");

        SubscriptionTableParser.ParseOutcome outcome = SubscriptionTableParser.parse("S1",
                Collections.singletonList(sub("SUB1", table.toString())));

        assertFalse(outcome.hasErrors());
        assertEquals(151, outcome.getPairs().size());
        assertEquals("SCH", outcome.getPairs().get(149).getSchema());
        assertEquals("T150", outcome.getPairs().get(149).getTable());
        assertEquals("OTHER", outcome.getPairs().get(150).getSchema());
        assertEquals("T1", outcome.getPairs().get(150).getTable());
    }

    @Test
    void shouldReturnEmptyOutcomeForNullOrEmptySubscriptionsAndSkipNullEntries() {
        SubscriptionTableParser.ParseOutcome nullOutcome = SubscriptionTableParser.parse("S1", null);
        assertFalse(nullOutcome.hasErrors());
        assertTrue(nullOutcome.getPairs().isEmpty());

        SubscriptionTableParser.ParseOutcome emptyOutcome =
                SubscriptionTableParser.parse("S1", new ArrayList<SourceTaskInput.SubscriptionInput>());
        assertFalse(emptyOutcome.hasErrors());
        assertTrue(emptyOutcome.getPairs().isEmpty());

        List<SourceTaskInput.SubscriptionInput> withNullEntry = new ArrayList<>();
        withNullEntry.add(null);
        SubscriptionTableParser.ParseOutcome nullEntryOutcome =
                SubscriptionTableParser.parse("S1", withNullEntry);
        assertFalse(nullEntryOutcome.hasErrors());
        assertTrue(nullEntryOutcome.getPairs().isEmpty());
    }

    @Test
    void shouldMaskExcerptKeepFirstAndEmptySegments() {
        assertEquals("S.***.", SubscriptionTableParser.maskExcerpt("S", "S.H."));
        assertEquals("S1.***", SubscriptionTableParser.maskExcerpt("S1", "S1.INVALID"));
        assertEquals("S1..***", SubscriptionTableParser.maskExcerpt("S1", "S1..T"));
        assertEquals("S1.***.***", SubscriptionTableParser.maskExcerpt("S1", "S1.H.T"));
        assertEquals("S1.", SubscriptionTableParser.maskExcerpt("S1", "S1."));
        assertEquals("***.***", SubscriptionTableParser.maskExcerpt("S1", "H.T"));
        assertEquals(".***.***", SubscriptionTableParser.maskExcerpt("S1", ".H.T"));
    }

    @Test
    void shouldKeepEmptySegmentsInMaskedExcerptForTrailingDots() {
        assertEquals("S1.***..", SubscriptionTableParser.maskExcerpt("S1", "S1.H.."));
    }

    @Test
    void shouldNotEchoNoDotUnknownPrefixNewlineControlOrSingleSensitiveSegment() {
        assertEquals("***", SubscriptionTableParser.maskExcerpt("S1", "SingleSensitiveSegment"));
        assertEquals("***", SubscriptionTableParser.maskExcerpt("S1", "S1"));
        assertEquals("***.***.***", SubscriptionTableParser.maskExcerpt("S1", "S2.HIS.SECRET_TABLE"));
        assertEquals("***.***.***", SubscriptionTableParser.maskExcerpt("S1", "s1.HIS.SECRET_TABLE"));
        assertEquals("***.***.***", SubscriptionTableParser.maskExcerpt("S1", "SECRET_PREFIX.HIS.T"));
        assertEquals("***", SubscriptionTableParser.maskExcerpt("S1", "S1.HIS.SECRET\nMORE"));
        assertEquals("***", SubscriptionTableParser.maskExcerpt("S1", "S1.HIS.SECRET\r\nMORE"));
        assertEquals("***", SubscriptionTableParser.maskExcerpt("S1", "S1.HIS.SECRET\tMORE"));
        assertEquals("***", SubscriptionTableParser.maskExcerpt("S1", null));
        assertEquals("S1.***.***", SubscriptionTableParser.maskExcerpt(" S1 ", "S1.HIS.T"));
        assertEquals("***.***.***", SubscriptionTableParser.maskExcerpt("S1\n", "S1.HIS.T"));
    }

    @Test
    void shouldEmitSafeExcerptsForConsecutiveCommasMultipleErrorsAndSensitiveSegments() {
        SubscriptionTableParser.ParseOutcome outcome = SubscriptionTableParser.parse("S1",
                Arrays.asList(
                        sub("SUB1", "S1.HIS.OK,,SecretNoDot,OtherPrefix.SecretSchema.SecretTable"),
                        sub("SUB2", "S1..SecretTable, S1 . HIS . ")));

        assertTrue(outcome.hasErrors());
        assertTrue(outcome.getPairs().isEmpty());
        assertEquals(4, outcome.getErrors().size());
        for (SourceModificationErrorVO error : outcome.getErrors()) {
            String serialized = error.getSourceId() + "|" + error.getSubscriptionId() + "|"
                    + error.getField() + "|" + error.getPosition() + "|" + error.getCode() + "|"
                    + error.getExcerpt() + "|" + error.getReason();
            assertFalse(serialized.contains("Secret"), serialized);
            assertFalse(serialized.contains("S2"), serialized);
        }
        SourceModificationErrorVO consecutive = findError(outcome, "SUB1", Integer.valueOf(3));
        assertEquals("E27", consecutive.getCode());
        assertEquals("***", consecutive.getExcerpt());
        SourceModificationErrorVO wrongPrefix = findError(outcome, "SUB1", Integer.valueOf(4));
        assertEquals("E28", wrongPrefix.getCode());
        assertEquals("***.***.***", wrongPrefix.getExcerpt());
        SourceModificationErrorVO missingSchema = findError(outcome, "SUB2", Integer.valueOf(1));
        assertEquals("E29", missingSchema.getCode());
        assertEquals("S1..***", missingSchema.getExcerpt());
        SourceModificationErrorVO spaces = findError(outcome, "SUB2", Integer.valueOf(2));
        assertEquals("E29", spaces.getCode());
        assertEquals("S1.***.", spaces.getExcerpt());
    }

    private static SourceModificationErrorVO findError(SubscriptionTableParser.ParseOutcome outcome,
                                                       String subscriptionId, Integer position) {
        for (SourceModificationErrorVO error : outcome.getErrors()) {
            if (subscriptionId.equals(error.getSubscriptionId())
                    && position != null && position.equals(error.getPosition())) {
                return error;
            }
        }
        return null;
    }
}
