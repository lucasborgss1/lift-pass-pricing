package dojo.liftpasspricing;

import static spark.Spark.after;
import static spark.Spark.get;
import static spark.Spark.port;
import static spark.Spark.put;

import java.time.LocalDate;

/** Rotas HTTP da API. Só lê os parâmetros e repassa para a regra e para o banco. */
public class PricesApi {

    private final PriceCalculator calculator;
    private final PriceDatabase database;

    public PricesApi(PriceCalculator calculator, PriceDatabase database) {
        this.calculator = calculator;
        this.database = database;
    }

    public void start(int portNumber) {
        port(portNumber);

        put("/prices", (req, res) -> {
            int cost = Integer.parseInt(req.queryParams("cost"));
            database.saveBaseCost(req.queryParams("type"), cost);
            return "";
        });

        get("/prices", (req, res) -> {
            String age = req.queryParams("age");
            String date = req.queryParams("date");
            int cost = calculator.calculate(req.queryParams("type"),
                    age != null ? Integer.valueOf(age) : null,
                    date != null ? LocalDate.parse(date) : null);
            return "{ \"cost\": " + cost + "}";
        });

        after((req, res) -> res.type("application/json"));
    }
}
