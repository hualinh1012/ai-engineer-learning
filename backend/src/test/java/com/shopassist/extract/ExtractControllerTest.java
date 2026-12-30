package com.shopassist.extract;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.shopassist.llm.FakeModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@Timeout(10)
class ExtractControllerTest {

    private static final String BODY = """
            {"message":"Where is order 8841?"}""";

    @Test
    void returnsTheTypedRequest() throws Exception {
        try (var model = FakeModel.answering("""
                {"intent":"ORDER_STATUS","orderNumber":"8841","product":null,"summary":"Asks where it is"}""")) {
            var response = post(model, BODY);

            assertEquals(200, response.getStatus());
            var body = response.getContentAsString();
            assertTrue(body.contains("\"intent\":\"ORDER_STATUS\""), body);
            assertTrue(body.contains("\"attempts\":1"), body);
        }
    }

    @Test
    void answers422WhenTheModelNeverGivesUsableOutput() throws Exception {
        try (var model = FakeModel.answering("I cannot do that")) {
            assertEquals(422, post(model, BODY).getStatus());
        }
    }

    @Test
    void answers502WhenTheModelIsDown() throws Exception {
        try (var model = new FakeModel(500, stream -> { })) {
            assertEquals(502, post(model, BODY).getStatus());
        }
    }

    @Test
    void rejectsAnEmptyMessageWithoutCallingTheModel() throws Exception {
        try (var model = FakeModel.answering("unused")) {
            assertEquals(400, post(model, "{\"message\":\" \"}").getStatus());
            assertEquals(0, model.receivedBodies.size());
        }
    }

    private static MockHttpServletResponse post(FakeModel model, String body) throws Exception {
        var controller = new ExtractController(new RequestExtractor(model.chatClient()));
        return MockMvcBuilders.standaloneSetup(controller).build()
                .perform(MockMvcRequestBuilders.post("/api/extract")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn().getResponse();
    }
}
