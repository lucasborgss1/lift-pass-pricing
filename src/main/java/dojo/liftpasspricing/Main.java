package dojo.liftpasspricing;

import java.sql.SQLException;

public class Main {

    static final int PORT = 4567;

    public static void main(String[] args) throws SQLException {
        createApi().start(PORT);

        System.out.println("API de preços rodando na porta " + PORT + ". Exemplo:\n"
                + "http://localhost:" + PORT + "/prices?type=1jour&age=30&date=2019-02-11");
    }

    /** Monta as dependências: conexão, acesso ao banco, regra de preço e rotas. */
    static PricesApi createApi() throws SQLException {
        Database connectionSource = Database.fromSystemProperty();
        connectionSource.createSchemaIfEmbedded();
        PriceDatabase database = new JdbcPriceDatabase(connectionSource);
        return new PricesApi(new PriceCalculator(database), database);
    }
}
