package com.jenishsoni.jiratriage.integration.jira;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jenishsoni.jiratriage.domain.OperationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DescriptionReaderTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void readsListsIncludingNestedOnes() throws Exception {
        assertEquals("- first\n- second\n- inner", read("""
                {"type":"orderedList","content":[
                  {"type":"listItem","content":[{"type":"paragraph","content":[{"type":"text","text":"first"}]}]},
                  {"type":"listItem","content":[{"type":"paragraph","content":[{"type":"text","text":"second"}]},
                    {"type":"bulletList","content":[
                      {"type":"listItem","content":[{"type":"paragraph","content":[{"type":"text","text":"inner"}]}]}]}]}]}"""));
        assertEquals("write a test", read("""
                {"type":"taskList","attrs":{"localId":"a"},"content":[
                  {"type":"taskItem","attrs":{"localId":"b","state":"TODO"},"content":[{"type":"text","text":"write a test"}]}]}"""));
    }

    @Test
    void readsTablesCodePanelsAndExpands() throws Exception {
        assertEquals("Browser | Result\nSafari | ", read("""
                {"type":"table","content":[
                  {"type":"tableRow","content":[
                    {"type":"tableHeader","content":[{"type":"paragraph","content":[{"type":"text","text":"Browser"}]}]},
                    {"type":"tableHeader","content":[{"type":"paragraph","content":[{"type":"text","text":"Result"}]}]}]},
                  {"type":"tableRow","content":[
                    {"type":"tableCell","content":[{"type":"paragraph","content":[{"type":"text","text":"Safari"}]}]},
                    {"type":"tableCell","content":[{"type":"paragraph"}]}]}]}"""));
        assertEquals("line 1\nline 2", read("""
                {"type":"codeBlock","attrs":{"language":"java"},"content":[{"type":"text","text":"line 1\\nline 2"}]}"""));
        assertEquals("Logs\ninside", read("""
                {"type":"expand","attrs":{"title":"Logs"},"content":[{"type":"panel","attrs":{"panelType":"info"},"content":[
                  {"type":"paragraph","content":[{"type":"text","text":"inside"}]}]}]}"""));
    }

    @Test
    void readsInlineNodes() throws Exception {
        assertEquals("Ask @Sam 🙂 by 2026-01-02 BLOCKED see https://example.invalid/x", read("""
                {"type":"paragraph","content":[{"type":"text","text":"Ask ","marks":[{"type":"strong"}]},
                  {"type":"mention","attrs":{"id":"1","text":"@Sam"}},{"type":"text","text":" "},
                  {"type":"emoji","attrs":{"shortName":":slight_smile:","text":"🙂"}},{"type":"text","text":" by "},
                  {"type":"date","attrs":{"timestamp":"1767312000000"}},{"type":"text","text":" "},
                  {"type":"status","attrs":{"text":"BLOCKED","color":"red"}},{"type":"text","text":" see "},
                  {"type":"inlineCard","attrs":{"url":"https://example.invalid/x"}}]}"""));
    }

    @Test
    void imagesRulesAndUnknownNodesDoNotFail() throws Exception {
        assertEquals("", read("{\"type\":\"rule\"}"));
        assertEquals("", read("{\"type\":\"mediaSingle\",\"content\":[{\"type\":\"media\",\"attrs\":{\"id\":\"x\",\"type\":\"file\"}}]}"));
        assertEquals("", read("{\"type\":\"somethingNew\"}"));
        assertEquals("kept", read("{\"type\":\"somethingNew\",\"content\":[{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"kept\"}]}]}"));
        assertEquals("", read("{\"type\":\"paragraph\"}"));
        assertEquals("", read("{\"type\":\"paragraph\",\"content\":[{\"type\":\"date\",\"attrs\":{\"timestamp\":\"soon\"}}]}"));
    }

    @Test
    void knowsWhatAPlainTextUpdateWouldLose() throws Exception {
        assertFalse(DescriptionReader.hasFormatting(MAPPER.nullNode()));
        assertFalse(formatted("{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"a\"},{\"type\":\"hardBreak\"}]}"));
        assertFalse(formatted("{\"type\":\"paragraph\"}"));
        assertTrue(formatted("{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"a\",\"marks\":[{\"type\":\"strong\"}]}]}"));
        assertTrue(formatted("{\"type\":\"paragraph\",\"content\":[{\"type\":\"mention\",\"attrs\":{\"id\":\"1\"}}]}"));
        assertTrue(formatted("{\"type\":\"rule\"}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"plain\"", "{}", "{\"type\":\"doc\",\"version\":2,\"content\":[]}", "{\"type\":\"doc\",\"version\":1}"})
    void rejectsAnythingThatIsNotAVersionOneDocument(String json) throws Exception {
        JsonNode node = MAPPER.readTree(json);
        assertEquals("UNSUPPORTED_DESCRIPTION", assertThrows(OperationException.class, () -> DescriptionReader.read(node)).code());
    }

    private static String read(String block) throws Exception { return DescriptionReader.read(document(block)); }
    private static boolean formatted(String block) throws Exception { return DescriptionReader.hasFormatting(document(block)); }
    private static JsonNode document(String block) throws Exception {
        return MAPPER.readTree("{\"type\":\"doc\",\"version\":1,\"content\":[" + block + "]}");
    }
}
