# Lift Pass Pricing: evolução de um sistema legado

Trabalho da disciplina Evolução de Software (UCSAL, 2026.2), turma ESW-NOT-PIT-6S-T2, com a professora Sheila Tirony de Almeida Silva. O objetivo é analisar, documentar e refatorar um sistema legado real. O sistema escolhido é uma API REST que calcula o preço de passes de teleférico de uma estação de esqui.

## Créditos

O código de partida é o [Lift Pass Pricing Refactoring Kata](https://github.com/martinsson/Refactoring-Kata-Lift-Pass-Pricing), criado por Johan Martinsson, na versão em Java portada por Peter Kofler. Trouxemos para a raiz deste repositório a pasta `java/` do kata e o script `database/initDatabase.sql`.

Código original usado para fins acadêmicos; este repositório contém modificações.

## O que a API faz

| Requisição | Resposta |
|---|---|
| `GET /prices?type=1jour&age=30&date=2019-02-11` | `200 {"cost":23}` |
| `GET /prices?type=night&age=70` | `200 {"cost":8}` |
| `PUT /prices?type=semana&cost=50` | `200`, cadastra ou altera o preço base do tipo |
| `GET /prices?age=30` | `400 {"error":"parâmetro obrigatório: type"}` |
| `GET /prices?type=vip&age=30` | `404 {"error":"tipo de passe não encontrado: vip"}` |

`type` é obrigatório. `age` é opcional e precisa ser um inteiro maior ou igual a zero. `date` é opcional e segue o formato `yyyy-MM-dd`. O preço depende do tipo de passe (`night` é o noturno; qualquer outro tipo cadastrado é cobrado como diurno), da idade e de a data ser uma segunda-feira que não é feriado. A regra completa está em [docs/01-ficha-tecnica.md](docs/01-ficha-tecnica.md).

## Como rodar

Só é preciso ter o JDK 21 e o Maven 3.9 ou mais novo. Não precisa instalar banco de dados.

```bash
mvn test
mvn compile exec:java
```

O primeiro comando roda os 49 testes. O segundo sobe a API em <http://localhost:4567>; para parar, use Ctrl+C.

### Exemplos com curl

No bash (Linux, macOS ou Git Bash):

```bash
curl "http://localhost:4567/prices?type=1jour&age=30&date=2019-02-11"
curl "http://localhost:4567/prices?type=1jour&age=30&date=2019-02-18"
curl -X PUT "http://localhost:4567/prices?type=semana&cost=50"
curl "http://localhost:4567/prices?type=semana&age=30&date=2019-02-14"
curl -i "http://localhost:4567/prices?type=vip&age=30"
```

No PowerShell, use `curl.exe` (no Windows PowerShell 5, `curl` sozinho é um apelido de outro comando):

```powershell
curl.exe "http://localhost:4567/prices?type=1jour&age=30&date=2019-02-11"
curl.exe "http://localhost:4567/prices?type=1jour&age=30&date=2019-02-18"
curl.exe -X PUT "http://localhost:4567/prices?type=semana&cost=50"
curl.exe "http://localhost:4567/prices?type=semana&age=30&date=2019-02-14"
curl.exe -i "http://localhost:4567/prices?type=vip&age=30"
```

As respostas esperadas são 23, 35 (18/02/2019 é feriado, então não há desconto de segunda), resposta vazia, 50 e um 404 com a mensagem de erro.

### Sobre o banco de dados

O kata original exigia um MySQL em `localhost:3306` com usuário `root` e senha `mysql`. Trocamos por um H2 em memória, que sobe junto com a aplicação e é criado a partir de `src/main/resources/db/init.sql` com os mesmos dados do script original. Os dados voltam ao estado inicial a cada execução.

Para usar outro banco, passe a URL JDBC pela propriedade `liftpass.db.url` e adicione o driver correspondente no `pom.xml`:

```bash
mvn compile exec:java -Dliftpass.db.url="jdbc:mysql://localhost:3306/lift_pass?user=root&password=mysql"
```

Nesse caso o schema precisa ser criado antes com `database/initDatabase.sql`.

### Rodando a versão legada

O histórico tem três marcos: `v0-original` (o kata como veio, que depende de MySQL), `v0-legado` (o mesmo código já rodando com H2 e com os testes de caracterização) e `v1-refatorado` (a versão final). Para comparar o comportamento antigo:

```bash
git checkout v0-legado
mvn compile exec:java
```

Nessa versão, `GET /prices?type=vip&age=30` responde erro 500 com uma página HTML. Para voltar à versão atual, use `git checkout main`.

## Estrutura

```text
src/main/java/dojo/liftpasspricing/
  Main.java                 monta as dependências e sobe o servidor
  PricesApi.java            rotas HTTP, validação e JSON
  PriceCalculator.java      regra de preço
  PriceDatabase.java        interface de acesso a dados usada pela regra
  JdbcPriceDatabase.java    SQL
  Database.java             URL da conexão e criação do schema no H2
src/main/resources/db/init.sql
src/test/java/dojo/liftpasspricing/
  PricesCharacterizationTest.java   18 casos gravados contra o legado
  PriceCalculatorTest.java          regra de preço com banco fake
  PricesApiTest.java                erros 400/404 e cadastro de preço
  JdbcPriceDatabaseTest.java        consultas SQL no H2
  FakePriceDatabase.java, TestServer.java   apoio aos testes
database/initDatabase.sql   script original do MySQL
docs/                       documentação das etapas
```

## Documentação

1. [Ficha técnica e funcionalidades](docs/01-ficha-tecnica.md)
2. [Engenharia reversa](docs/02-engenharia-reversa.md)
3. [Débito técnico](docs/03-debito-tecnico.md)
4. [Plano de evolução e viabilidade](docs/04-plano-de-evolucao.md)
5. [Antes e depois](docs/05-antes-e-depois.md)
6. [Relatório técnico (PDF)](docs/06-relatorio-tecnico.pdf)

## Integrantes

| Integrante | Papel |
|---|---|
| Lucas de Almeida Borges | Etapa 1 e preparação da plataforma (Java 21, H2, CI) |
| Lucas Almeida dos Santos | Etapa 2 (engenharia reversa e débito técnico) e rede de testes |
| Murilo Carvalho Jesus de Oliveira | Etapa 3 (refatoração da regra e da API) e plano de evolução |
