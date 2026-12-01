package com.triphuddle.api.destination.trip;

/**
 * The strict JSON schema of Huddle AI's answer, as the openai worker asks for it.
 */
final class AssistantSchemas {

    static final String PROPOSAL = """
            {"type":["object","null"],"properties":{
              "type":{"type":"string","enum":["REPLACE_DAY","ADD_ITEMS","REMOVE_ITEMS","SUGGEST_PLACES"]},
              "itineraryId":{"type":"string"},"dayNumber":{"type":"integer"},"summary":{"type":"string"},
              "items":{"type":"array","items":%s},
              "removeItemIds":{"type":"array","items":{"type":"string"}},
              "placeIds":{"type":"array","items":{"type":"string"}}},
             "required":["type","itineraryId","dayNumber","summary","items","removeItemIds","placeIds"],
             "additionalProperties":false}""".formatted(ItinerarySchemas.ITEM);

    static final String ANSWER = """
            {"type":"object","properties":{"reply":{"type":"string"},"proposal":%s},
             "required":["reply","proposal"],"additionalProperties":false}""".formatted(PROPOSAL);

    private AssistantSchemas() {
    }
}
