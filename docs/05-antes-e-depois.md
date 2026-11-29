# Evidências: antes e depois

Comparação entre a tag `v0-original` (o kata como veio) e a tag `v1-refatorado`. Os trechos "antes" foram copiados de `Prices.java` original; os trechos "depois" são o código atual. Para cada mudança indicamos a refatoração do catálogo de Fowler (2020) e o teste que garante que o comportamento se manteve.

A regra que seguimos foi a de Feathers (2013): primeiro uma rede de testes sobre o comportamento existente, depois a mudança. Os 18 casos de `PricesCharacterizationTest` foram escritos e validados contra a lambda original (commit `test: adiciona testes de caracterização do GET /prices`, tag `v0-legado`) e passaram sem nenhuma alteração em todos os commits seguintes.

## 1. Conexão global trocada por uma conexão por operação

Antes (`Prices.java`, linha 22, e `Main.java`, linhas 20-26):

```java
final Connection connection = DriverManager.getConnection("jdbc:mysql://localhost:3306/lift_pass", "root", "mysql");
// ... a mesma connection é usada por todas as requisições
Runtime.getRuntime().addShutdownHook(new Thread(() -> { connection.close(); ... }));
```

Depois (`Database.java` e `JdbcPriceDatabase.java`):

```java
public static Database fromSystemProperty() {
    return new Database(System.getProperty("liftpass.db.url", DEFAULT_URL));
}

public Optional<Integer> findBaseCost(String type) {
    try (Connection connection = database.connect();
            PreparedStatement stmt = connection.prepareStatement("SELECT cost FROM base_price WHERE type = ?")) {
```

Refatorações: Encapsulate Variable e Move Function. A URL deixou de ser fixa e cada operação abre e fecha a própria conexão com try-with-resources, então uma conexão perdida não derruba mais a aplicação inteira e não há uma `Connection` dividida entre as threads do Jetty. O H2 fica com `DB_CLOSE_DELAY=-1` para os dados em memória sobreviverem entre uma conexão e outra.

Testes: `JdbcPriceDatabaseTest` (quatro testes, num H2 separado) e toda a caracterização, que passa pela camada nova.

## 2. Laço sobre todos os feriados trocado por uma consulta

Antes (linhas 63-80):

```java
try (PreparedStatement holidayStmt = connection.prepareStatement( //
        "SELECT * FROM holidays")) {
    try (ResultSet holidays = holidayStmt.executeQuery()) {
        while (holidays.next()) {
            Date holiday = holidays.getDate("holiday");
            if (req.queryParams("date") != null) {
                Date d = isoFormat.parse(req.queryParams("date"));
                if (d.getYear() == holiday.getYear() && //
                    d.getMonth() == holiday.getMonth() && //
                    d.getDate() == holiday.getDate()) {
                    isHoliday = true;
                }
            }
        }
    }
}
```

Depois (`JdbcPriceDatabase.isHoliday`):

```java
PreparedStatement stmt = connection.prepareStatement("SELECT 1 FROM holidays WHERE holiday = ?")
stmt.setObject(1, date);
return result.next();
```

Refatoração: Substitute Algorithm (o catálogo também sugere Replace Loop with Pipeline; aqui o "pipeline" é o próprio `WHERE` do banco). O código antigo lia a tabela inteira e convertia a data da requisição de novo em cada volta do laço, usando três métodos depreciados de `Date`. Agora o banco responde se aquela data é feriado.

Testes: `JdbcPriceDatabaseTest.recognizesHolidays` e os casos de 18/02/2019 na caracterização.

## 3. Regra de preço separada do HTTP

Antes, as 80 linhas da lambda do `GET /prices` (linhas 42-121) liam `req.queryParams`, executavam SQL, calculavam e montavam a resposta. Não havia como chamar a regra sem um servidor rodando.

Depois (`PricesApi.java`):

```java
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
```

Refatorações: Split Phase (ler a entrada, calcular, formatar a saída) e Extract Class (`PriceCalculator`, `JdbcPriceDatabase`, `PricesApi`). Foi feito em passos pequenos: primeiro o SQL saiu para trás da interface `PriceDatabase`, depois a regra foi movida para `PriceCalculator` sem mudar nenhuma linha da lógica, e só então ganhou testes próprios. A interface é a costura que permite testar a regra com o `FakePriceDatabase`.

Testes: os 13 testes de `PriceCalculatorTest`, que rodam em cerca de 40 ms sem servidor e sem banco.

## 4. Condicionais aninhadas trocadas por guard clauses

Antes (linhas 91-106, parte do bloco de cinco níveis):

```java
if (age != null && age < 15) {
    return "{ \"cost\": " + (int) Math.ceil(result.getInt("cost") * .7) + "}";
} else {
    if (age == null) {
        double cost = result.getInt("cost") * (1 - reduction / 100.0);
        return "{ \"cost\": " + (int) Math.ceil(cost) + "}";
    } else {
        if (age > 64) {
            double cost = result.getInt("cost") * .75 * (1 - reduction / 100.0);
            return "{ \"cost\": " + (int) Math.ceil(cost) + "}";
        } else {
            double cost = result.getInt("cost") * (1 - reduction / 100.0);
            return "{ \"cost\": " + (int) Math.ceil(cost) + "}";
        }
    }
}
```

Depois (`PriceCalculator.dayPrice`):

```java
if (age != null && age < CHILD_UNDER_AGE) {
    return roundUp(baseCost * CHILD_DAY_FACTOR);
}
double ageFactor = age != null && age > SENIOR_OVER_AGE ? SENIOR_DAY_FACTOR : 1;
return roundUp(baseCost * ageFactor * (1 - mondayReductionPercent(date) / 100.0));
```

Refatorações: Replace Nested Conditional with Guard Clauses, Consolidate Conditional Expression (os ramos "sem idade" e "de 15 a 64" eram iguais e viraram um só) e Decompose Conditional (`mondayReductionPercent`, `nightPrice`, `dayPrice`). O cálculo de criança, adulto e idoso virou uma fórmula só, com um fator por faixa de idade.

Como a fórmula única mexe com ponto flutuante, além dos testes comparamos a regra antiga e a nova por força bruta: todos os tipos, idades de 0 a 100 e sem idade, todos os dias de 2019 e preços base de 1 a 120, num total de 13.439.520 combinações e nenhuma diferença. Isso funciona porque multiplicar por `1` não muda um `double`, então `baseCost * 1 * x` dá exatamente o mesmo valor que `baseCost * x`.

Testes: `PriceCalculatorTest` e a caracterização.

## 5. Números mágicos trocados por constantes

Antes: `age < 6`, `age < 15`, `age > 64`, `reduction = 35`, `* .7`, `* .75`, `* .4` e `DAY_OF_WEEK == 2`, espalhados pelos `if`.

Depois:

```java
static final String NIGHT_PASS = "night";

private static final int FREE_UNDER_AGE = 6;
private static final int CHILD_UNDER_AGE = 15;
private static final int SENIOR_OVER_AGE = 64;
private static final int MONDAY_REDUCTION_PERCENT = 35;
private static final double CHILD_DAY_FACTOR = 0.7;
private static final double SENIOR_DAY_FACTOR = 0.75;
private static final double SENIOR_NIGHT_FACTOR = 0.4;
```

Refatoração: Replace Magic Literal. Os limites agora ficam no topo da classe com nomes que dizem o que significam. O `DAY_OF_WEEK == 2` (domingo é 1 no `Calendar`) virou `DayOfWeek.MONDAY`.

## 6. `Date` e `Calendar` trocados por `java.time`

Antes (linhas 61, 82-88):

```java
DateFormat isoFormat = new SimpleDateFormat("yyyy-MM-dd");
...
Calendar calendar = Calendar.getInstance();
calendar.setTime(isoFormat.parse(req.queryParams("date")));
if (!isHoliday && calendar.get(Calendar.DAY_OF_WEEK) == 2) {
    reduction = 35;
}
```

Depois (`PriceCalculator.mondayReductionPercent`):

```java
if (date == null || date.getDayOfWeek() != DayOfWeek.MONDAY || database.isHoliday(date)) {
    return 0;
}
return MONDAY_REDUCTION_PERCENT;
```

Refatoração: Substitute Algorithm. `LocalDate` é imutável, não depende de fuso horário e não aceita datas inexistentes. O `SimpleDateFormat`, além de não ser seguro entre threads, transformava `2019-02-30` em 2 de março sem avisar.

## 7. JSON concatenado trocado por Jackson

Antes, oito montagens de texto como `"{ \"cost\": " + (int) Math.ceil(cost) + "}"`, e páginas HTML nos erros.

Depois:

```java
private static String toJson(Object value) {
    try {
        return JSON.writeValueAsString(value);
    } catch (JsonProcessingException e) {
        throw new IllegalStateException("erro ao gerar o JSON da resposta", e);
    }
}
```

Refatorações: Extract Function e Substitute Algorithm. O formato da resposta mudou de `{ "cost": 23}` para `{"cost":23}`, que é o mesmo JSON sem os espaços. Os testes de caracterização sempre leram a resposta com um parser JSON, e não comparando o texto, justamente para permitir essa troca.

## 8. Erro 500 trocado por 400 e 404

Antes, qualquer parâmetro errado virava uma exceção sem tratamento e o Spark respondia `500 Internal Server Error` com uma página HTML. Depois, `PricesApi` valida os parâmetros e um único `exception(IllegalArgumentException.class, ...)` transforma os erros de entrada em `400` com `{"error": "..."}`. Tipo de passe não cadastrado responde `404`.

Testes: os 14 casos de `PricesApiTest`.

## Mudanças de comportamento intencionais

Todo o resto foi mantido igual ao legado. As mudanças abaixo foram feitas de propósito e estão cobertas por testes.

| Requisição | Antes | Depois |
|---|---|---|
| `GET /prices` sem `type` | 500 (HTML) | 400, `parâmetro obrigatório: type` |
| `GET /prices?type=vip&age=30` | 500 | 404, `tipo de passe não encontrado: vip` |
| `GET /prices?type=vip&age=5` | 200, `{ "cost": 0}` para um tipo que não existe | 404 |
| `GET /prices?type=1jour&age=abc` | 500 | 400 |
| `GET /prices?type=1jour&age=-3` | 200, custo 0 | 400 |
| `GET /prices?type=1jour&date=amanha` | 500 | 400 |
| `GET /prices?type=1jour&date=2019-02-30` | 200, tratado como 02/03/2019 | 400 |
| `PUT /prices?type=x&cost=abc` ou sem `cost` | 500 | 400 |
| `PUT /prices?type=x&cost=-1` | 200, grava preço negativo | 400 |

A data estrita entrou antes do resto: a partir do commit que troca `Date` por `java.time`, `2019-02-30` deixou de ser aceito e passou a dar erro 500. O 400 só veio no commit de validação. Nenhum teste de caracterização usava datas inválidas, então nenhum precisou mudar.

Mantivemos dois comportamentos estranhos, porque são regra de negócio e não erro técnico: o passe noturno sem idade continua saindo de graça, e crianças de 6 a 14 anos continuam sem o desconto de segunda (o `TODO` do legado). Os dois estão comentados no código e testados em `PriceCalculatorTest`.

## Métricas

| Métrica | Antes (`v0-original`) | Depois (`v1-refatorado`) |
|---|---|---|
| Complexidade ciclomática do método mais complexo | 20 (lambda do `GET`) | 5 (`dayPrice`) |
| Maior método | 80 linhas (lambda do `GET`) | 31 linhas (`PricesApi.start`, que só registra rotas); na regra, 10 linhas (`dayPrice`) |
| Aninhamento máximo de estruturas de controle | 5 níveis | 1 nível |
| Montagens manuais de JSON | 8 | 0 |
| Leituras `result.getInt("cost")` | 6 | 1 (em `JdbcPriceDatabase`) |
| Chamadas a `Math.ceil` | 5 | 1 (em `roundUp`) |
| Classes de produção | 2 (158 linhas) | 6 (336 linhas, contando comentários) |
| Testes automatizados | 1, que esperava `"putSomethingHere"` e falhava sem MySQL | 49, todos passando |
| Tempo da suíte | não roda sem MySQL | cerca de 1,5 s nos testes e 4 s com o Maven |
| Java / Spark | 8 / 2.7.2 | 21 / 2.9.4 |
| Entradas conhecidas que davam erro 500 | 6 | 0 |
| Passos para rodar | instalar MySQL, criar usuário `root` com senha `mysql`, rodar o script, `mvn compile exec:java` | `mvn compile exec:java` |

O número de linhas de produção dobrou. Isso era esperado: o código antigo era curto porque fazia tudo num lugar só e não validava nada. A maior parte das linhas novas é validação de entrada, tratamento de erro e assinaturas de métodos pequenos.

A complexidade ciclomática foi contada com o mesmo critério do [doc 03](03-debito-tecnico.md). Em `PriceCalculator`: `calculate` 1, `price` 4, `nightPrice` 3, `dayPrice` 5, `mondayReductionPercent` 4, `roundUp` 1.

## Dois pontos de projeto

Não criamos um `enum` para o tipo de passe. O `PUT /prices` cadastra tipos novos em tempo de execução e o legado cobra todos eles como passe diurno; um `enum` fecharia a lista no código e quebraria isso. O teste `PricesApiTest.registeredTypeIsPricedAsDayPass` cadastra o tipo `semana` e confere que ele é cobrado como diurno.

Criamos a classe de apoio `TestServer`. O Spark guarda o servidor em estado estático, então só pode existir uma aplicação por processo. Sem uma classe que suba o servidor uma única vez, `PricesCharacterizationTest` e `PricesApiTest` tentariam iniciar o Spark duas vezes na mesma porta. A classe também concentra o `HttpClient` do JDK, que substituiu o REST Assured.
