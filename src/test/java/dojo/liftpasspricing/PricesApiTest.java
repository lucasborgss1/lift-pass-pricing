package dojo.liftpasspricing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.http.HttpResponse;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Respostas de erro da API e cadastro de preço. No legado todos estes erros eram 500. */
class PricesApiTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @BeforeAll
    static void startServer() throws Exception {
        TestServer.start();
    }

    @Test
    void missingTypeIsBadRequest() throws Exception {
        JsonNode body = assertJsonError(400, TestServer.get("/prices?age=30"));
        assertEquals("parâmetro obrigatório: type", body.get("error").asText());
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "-3", "12.5"})
    void invalidAgeIsBadRequest(String age) throws Exception {
        assertJsonError(400, TestServer.get("/prices?type=1jour&age=" + age));
    }

    @ParameterizedTest
    @ValueSource(strings = {"amanha", "2019-02-30", "11/02/2019"})
    void invalidDateIsBadRequest(String date) throws Exception {
        assertJsonError(400, TestServer.get("/prices?type=1jour&date=" + date));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/prices?type=vip&age=30", "/prices?type=vip&age=5"})
    void unknownTypeIsNotFound(String pathAndQuery) throws Exception {
        JsonNode body = assertJsonError(404, TestServer.get(pathAndQuery));
        assertEquals("tipo de passe não encontrado: vip", body.get("error").asText());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/prices?type=x&cost=abc", "/prices?type=x&cost=-1", "/prices?type=x", "/prices?cost=10"})
    void invalidPutIsBadRequest(String pathAndQuery) throws Exception {
        assertJsonError(400, TestServer.put(pathAndQuery));
    }

    @Test
    void registeredTypeIsPricedAsDayPass() throws Exception {
        assertEquals(200, TestServer.put("/prices?type=semana&cost=50").statusCode());

        HttpResponse<String> response = TestServer.get("/prices?type=semana&age=30&date=2019-02-14");

        assertEquals(200, response.statusCode());
        assertEquals(50, JSON.readTree(response.body()).get("cost").asInt());
    }

    private static JsonNode assertJsonError(int expectedStatus, HttpResponse<String> response) throws Exception {
        assertEquals(expectedStatus, response.statusCode());
        assertEquals("application/json", response.headers().firstValue("Content-Type").orElse(""));
        JsonNode body = JSON.readTree(response.body());
        assertTrue(body.hasNonNull("error"), response.body());
        return body;
    }
}
