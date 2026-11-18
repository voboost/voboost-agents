package ru.voboost.agents.phone;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Host hook composition; this does not execute an HFP dial or render a phone screen. */
class PhonePreservedLookupPipelineTest {
    @Test
    void fullNumberHookOutputRemainsMatchableAcrossAllThreeLookupConsumers() throws Throwable {
        PhoneAgentTest.Fixture fixture = new PhoneAgentTest.Fixture(PhoneAgent.PHONE);
        PhoneAgent agent = new PhoneAgent();
        agent.start(fixture.context);
        try {
            com.qinggan.bluetoothphone.bean.LocalContactInfo contact =
                    new com.qinggan.bluetoothphone.bean.LocalContactInfo();
            com.qinggan.bluetoothphone.bean.BTLocalPhoneNumber entry =
                    new com.qinggan.bluetoothphone.bean.BTLocalPhoneNumber();
            contact.numbers.add(entry);
            com.qinggan.bluetoothphone.bean.LocalCallLogInfo call =
                    new com.qinggan.bluetoothphone.bean.LocalCallLogInfo();
            com.qinggan.aar_phone.bean.LocalCallLogInfo card =
                    new com.qinggan.aar_phone.bean.LocalCallLogInfo();
            Object[] consumers = {contact, call, card};
            String[] layouts = {"+7 (912) 345-67-89", "+7\u00a0912\u00a0345-67-89", "+79123456789"};
            for (String layout : layouts) {
                for (int namespace = 0; namespace < 2; namespace++) {
                    String preserved =
                            (String)
                                    fixture.callbacks
                                            .get(namespace)
                                            .invoke(new Object[] {null, "  " + layout + "  "});
                    assertEquals(layout, preserved);
                    assertTrue(preserved.startsWith("+7"));
                    entry.number = preserved;
                    call.number = preserved;
                    card.number = preserved;
                    for (int lookup = 0; lookup < consumers.length; lookup++) {
                        assertEquals(
                                Boolean.TRUE,
                                fixture.callbacks
                                        .get(lookup + 2)
                                        .invoke(new Object[] {consumers[lookup], "+79123456789"}));
                        assertEquals(
                                Boolean.FALSE,
                                fixture.callbacks
                                        .get(lookup + 2)
                                        .invoke(new Object[] {consumers[lookup], "+79123456780"}));
                    }
                    assertEquals(layout, entry.number);
                    assertEquals(layout, call.number);
                    assertEquals(layout, card.number);
                }
            }
        } finally {
            agent.stop();
        }
    }
}
