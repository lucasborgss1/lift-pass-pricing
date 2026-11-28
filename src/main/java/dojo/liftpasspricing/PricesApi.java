package dojo.liftpasspricing;

import static spark.Spark.after;
import static spark.Spark.exception;
import static spark.Spark.get;
import static spark.Spark.port;
import static spark.Spark.put;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Rotas HTTP da API. Valida os parâmetros e repassa para a regra e para o banco.
 * Parâmetro inválido responde 400 e tipo de passe inexistente responde 404, sempre em JSON.
 */
public class PricesApi {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final PriceCalculator calculator;
    private final PriceDatabase database;

    public PricesApi(PriceCalculator calculator, PriceDatabase database) {
        this.calculator = calculator;
        this.database = database;
    }

    public void start(int portNumber) {
        port(portNumber);

        put("/prices", (req, res) -> {
            String type = required("type", req.queryParams("type"));
            int cost = required("cost", nonNegativeInt("cost", req.queryParams("cost")));
            database.saveBaseCost(type, cost);
            return "";
        });

        get("/prices", (req, res) -> {
            String type = required("type", req.queryParams("type"));
            Integer age = nonNegativeInt("age", req.queryParams("age"));
            LocalDate date = isoDate("date", req.queryParams("date"));

            Optional<Integer> cost = calculator.calculate(type, age, date);
            if (cost.isEmpty()) {
                res.status(404);
                return error("tipo de passe não encontrado: " + type);
            }
            return toJson(Map.of("cost", cost.get()));
        });

        exception(IllegalArgumentException.class, (e, req, res) -> {
            res.status(400);
            res.type("application/json");
            res.body(error(e.getMessage()));
        });

        after((req, res) -> res.type("application/json"));
    }

    private static <T> T required(String name, T value) {
        if (value == null || value.toString().isBlank()) {
            throw new IllegalArgumentException("parâmetro obrigatório: " + name);
        }
        return value;
    }

    private static Integer nonNegativeInt(String name, String value) {
        if (value == null) {
            return null;
        }
        String message = name + " deve ser um número inteiro maior ou igual a zero";
        int number;
        try {
            number = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(message, e);
        }
        if (number < 0) {
            throw new IllegalArgumentException(message);
        }
        return number;
    }

    private static LocalDate isoDate(String name, String value) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(name + " deve ser uma data válida no formato yyyy-MM-dd", e);
        }
    }

    private static String error(String message) {
        return toJson(Map.of("error", message));
    }

    private static String toJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("erro ao gerar o JSON da resposta", e);
        }
    }
}
