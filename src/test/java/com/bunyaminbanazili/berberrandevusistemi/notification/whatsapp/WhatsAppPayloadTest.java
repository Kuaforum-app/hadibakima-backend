package com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WhatsAppPayloadTest {

    @Test
    void recipient_formats() {
        assertEquals("905321234567", CloudApiWhatsAppGateway.recipient("5321234567"));
        assertEquals("4915123456789", CloudApiWhatsAppGateway.recipient("+4915123456789"));
        assertNull(CloudApiWhatsAppGateway.recipient(""));
        assertNull(CloudApiWhatsAppGateway.recipient("12345"));
        assertNull(CloudApiWhatsAppGateway.recipient(null));
    }

    @Test
    void payload_structure() {
        WhatsAppTemplate t = new WhatsAppTemplate(
                "5321234567",
                "appointment_reminder",
                List.of("Ahmet", "14:00"),
                List.of("CONFIRM", "CANCEL", "RESCHEDULE"),
                "token123"
        );
        Map<String, Object> payload = CloudApiWhatsAppGateway.payload("905321234567", t, "tr");

        assertEquals("whatsapp", payload.get("messaging_product"));
        assertEquals("905321234567", payload.get("to"));
        assertEquals("template", payload.get("type"));

        @SuppressWarnings("unchecked")
        Map<String, Object> template = (Map<String, Object>) payload.get("template");
        assertEquals("appointment_reminder", template.get("name"));
        assertEquals(Map.of("code", "tr"), template.get("language"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> components = (List<Map<String, Object>>) template.get("components");
        assertEquals(5, components.size());

        // 0: body
        assertEquals("body", components.get(0).get("type"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> bodyParams = (List<Map<String, Object>>) components.get(0).get("parameters");
        assertEquals(2, bodyParams.size());
        assertEquals("text", bodyParams.get(0).get("type"));
        assertEquals("Ahmet", bodyParams.get(0).get("text"));

        // 1: quick_reply index 0
        assertEquals("button", components.get(1).get("type"));
        assertEquals("quick_reply", components.get(1).get("sub_type"));
        assertEquals("0", components.get(1).get("index"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> btn1Params = (List<Map<String, Object>>) components.get(1).get("parameters");
        assertEquals("payload", btn1Params.get(0).get("type"));
        assertEquals("CONFIRM", btn1Params.get(0).get("payload"));

        // 2: quick_reply index 1
        assertEquals("1", components.get(2).get("index"));

        // 3: quick_reply index 2
        assertEquals("2", components.get(3).get("index"));

        // 4: url button index 3 (after 3 quick replies)
        assertEquals("button", components.get(4).get("type"));
        assertEquals("url", components.get(4).get("sub_type"));
        assertEquals("3", components.get(4).get("index"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> urlParams = (List<Map<String, Object>>) components.get(4).get("parameters");
        assertEquals("text", urlParams.get(0).get("type"));
        assertEquals("token123", urlParams.get(0).get("text"));
    }

    @Test
    void disabled_gateway_returns_empty() {
        WhatsAppProperties props = new WhatsAppProperties(false, "token", "123", null, null, null, null);
        CloudApiWhatsAppGateway gateway = new CloudApiWhatsAppGateway(props, new ObjectMapper());
        WhatsAppTemplate t = new WhatsAppTemplate("5321234567", "name", List.of(), List.of(), null);
        assertTrue(gateway.send(t).isEmpty());
    }

    @Test
    void enabled_but_missing_token_returns_empty() {
        WhatsAppProperties props = new WhatsAppProperties(true, "", "123", null, null, null, null);
        CloudApiWhatsAppGateway gateway = new CloudApiWhatsAppGateway(props, new ObjectMapper());
        WhatsAppTemplate t = new WhatsAppTemplate("5321234567", "name", List.of(), List.of(), null);
        assertTrue(gateway.send(t).isEmpty());
    }

    @Test
    void enabled_but_missing_phone_number_id_returns_empty() {
        WhatsAppProperties props = new WhatsAppProperties(true, "token", "", null, null, null, null);
        CloudApiWhatsAppGateway gateway = new CloudApiWhatsAppGateway(props, new ObjectMapper());
        WhatsAppTemplate t = new WhatsAppTemplate("5321234567", "name", List.of(), List.of(), null);
        assertTrue(gateway.send(t).isEmpty());
    }

    @Test
    void properties_defaults() {
        WhatsAppProperties p1 = new WhatsAppProperties(true, "t", "id", null, null, null, null);
        assertEquals("v23.0", p1.version());
        assertEquals("tr", p1.lang());

        WhatsAppProperties p2 = new WhatsAppProperties(true, "t", "id", null, null, "  v22.0  ", "  en  ");
        assertEquals("v22.0", p2.version());
        assertEquals("en", p2.lang());
    }

    @Test
    void template_null_lists_become_empty() {
        WhatsAppTemplate t = new WhatsAppTemplate("5321234567", "name", null, null, null);
        assertNotNull(t.bodyParams());
        assertNotNull(t.quickReplyPayloads());
        assertTrue(t.bodyParams().isEmpty());
        assertTrue(t.quickReplyPayloads().isEmpty());
        assertNull(t.urlButtonParam());
    }

    @Test
    void template_lists_are_immutable_copies() {
        var body = new java.util.ArrayList<>(List.of("a"));
        var quick = new java.util.ArrayList<>(List.of("b"));
        WhatsAppTemplate t = new WhatsAppTemplate("5321234567", "name", body, quick, null);
        body.add("mutated");
        quick.add("mutated");
        assertEquals(1, t.bodyParams().size());
        assertEquals(1, t.quickReplyPayloads().size());
    }
}
