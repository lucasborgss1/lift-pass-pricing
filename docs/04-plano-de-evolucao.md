# Plano de evolução e análise de viabilidade (Etapa 3)

Este documento registra o que já foi modernizado, o que propomos como próximos passos e quanto isso custa. As decisões partem do diagnóstico do [doc 03](03-debito-tecnico.md).

## O que foi atualizado

| Item | Antes (`v0-original`) | Depois (`v1-refatorado`) | Motivo |
|---|---|---|---|
| Java | 8 | 21 (LTS) | Java 8 está fora do suporte público gratuito. O 21 traz `java.time` maduro, `HttpClient` e suporte até pelo menos 2028 |
| Spark Java | 2.7.2 | 2.9.4 | Última versão publicada, com Jetty embutido mais recente |
| Banco | MySQL externo, URL fixa | H2 embutido em modo MySQL, URL configurável | Projeto roda sem instalar nada; o MySQL continua possível pela propriedade `liftpass.db.url` |
| Testes | JUnit 5 + REST Assured, 1 teste vazio | JUnit 5, 49 testes | REST Assured trazia muitas dependências para fazer o que o `HttpClient` do JDK já faz |
| JSON | Concatenação de texto | Jackson 2.22 | Saída sempre válida, inclusive nas mensagens de erro |
| Datas | `Date`, `Calendar`, `SimpleDateFormat` | `LocalDate`, `DayOfWeek` | API antiga é mutável, depende de fuso e aceita datas inválidas |
| Integração contínua | Nenhuma | GitHub Actions com `mvn -B verify` | Todo push roda a suíte |

Não migramos de framework web. O Spark está parado desde 2022, mas a API tem duas rotas e o código que depende dele ficou concentrado em `PricesApi`. Trocar agora seria um custo sem benefício imediato, e a separação em camadas deixou essa troca barata para quando for necessária (ver trabalhos futuros).

## Modularização

Antes, uma única lambda fazia tudo. Depois da refatoração cada classe tem um motivo para mudar.

```mermaid
flowchart LR
    subgraph Antes
        A1[Main] --> A2["Prices.createApp()<br/>HTTP + SQL + regra + JSON<br/>Connection global"]
        A2 --> A3[(MySQL)]
    end
    subgraph Depois
        B1[Main<br/>monta as dependências] --> B2[PricesApi<br/>rotas, validação, JSON]
        B2 --> B3[PriceCalculator<br/>regra de preço]
        B3 --> B4[[PriceDatabase<br/>interface]]
        B2 --> B4
        B4 --> B5[JdbcPriceDatabase<br/>SQL]
        B5 --> B6[Database<br/>URL e schema]
        B6 --> B7[(H2 ou MySQL)]
    end
```

| Classe | Responsabilidade | Muda quando |
|---|---|---|
| `Main` | Cria os objetos e sobe o servidor | A forma de montar a aplicação mudar |
| `PricesApi` | Lê e valida parâmetros, traduz resultado em HTTP e JSON | O contrato HTTP mudar |
| `PriceCalculator` | Regra de preço | O negócio mudar um desconto ou faixa de idade |
| `PriceDatabase` | Contrato de acesso a dados usado pela regra | A regra precisar de um dado novo |
| `JdbcPriceDatabase` | SQL | O schema mudar |
| `Database` | URL da conexão e criação do schema no H2 | O banco mudar |

O `PriceCalculator` não conhece Spark, JDBC nem JSON. Por isso seus testes rodam em milissegundos com o `FakePriceDatabase`, que guarda tudo em memória.

Uma decisão de projeto que vale registrar: não criamos um `enum` para o tipo de passe. O `PUT /prices` aceita qualquer tipo novo, e o legado cobra todo tipo diferente de `night` como passe diurno (requisito RF08 do [doc 02](02-engenharia-reversa.md)). Um `enum` fecharia os tipos no código e quebraria esse comportamento. O tipo continua sendo texto, com a constante `NIGHT_PASS` para o único caso especial, e "tipo desconhecido" passou a significar "não cadastrado no banco", o que agora responde 404.

## Trabalhos futuros

Ordenamos as propostas pelo valor para o negócio em relação ao esforço.

1. **Autenticação no `PUT /prices`.** Hoje qualquer cliente que alcance a API pode mudar o preço de um passe. Uma chave de API simples num cabeçalho já resolve o risco principal. Esforço baixo, valor alto.
2. **Banco servidor com migrações versionadas (Flyway).** O H2 em memória serve para desenvolvimento e testes, mas perde os dados quando o processo para. Para produção, o caminho é PostgreSQL ou MySQL com o schema versionado em scripts do Flyway, no lugar do `init.sql` e do `initDatabase.sql` mantidos à mão.
3. **Cotação de vários passes numa chamada.** É a funcionalidade nova que o kata pede (uma família compra passes de idades diferentes). Com a regra isolada, basta um `POST /quotes` que chame o `PriceCalculator` para cada pessoa; no legado isso exigiria duplicar a lambda.
4. **Decisão sobre o desconto de segunda para crianças.** O `TODO` do legado continua no código. É uma pergunta para o negócio, não para os desenvolvedores; se a resposta for "sim", a mudança é uma linha em `dayPrice` e um teste.
5. **Migração para Javalin ou Spring Boot.** O Spark não recebe atualizações desde 2022. O Javalin tem API parecida e seria a troca mais barata, porque só `PricesApi` e `TestServer` dependem do framework. O Spring Boot faz sentido se a API crescer e precisar de segurança, métricas e configuração por ambiente prontas.

## Estimativa de esforço

As horas da parte já feita foram registradas pelo grupo; as da parte futura são estimativas para uma pessoa que já conhece o código.

| Atividade | Horas |
|---|---|
| Análise do legado, ficha técnica e engenharia reversa | 10 |
| Atualização de plataforma (Java 21, H2, CI) | 6 |
| Testes de caracterização e unitários | 8 |
| Refatorações (camadas, `java.time`, Jackson, validação) | 12 |
| Documentação de débito técnico, plano e evidências | 10 |
| **Total já realizado** | **46** |
| Autenticação no `PUT` | 4 |
| Banco servidor com Flyway | 8 |
| Cotação de vários passes | 6 |
| Migração para Javalin | 6 |
| **Total proposto** | **24** |

## Cronograma proposto

```mermaid
gantt
    dateFormat YYYY-MM-DD
    title Próximos passos (semanas de 10 h)
    section Segurança
    Autenticação no PUT          :a1, 2026-12-01, 3d
    section Dados
    PostgreSQL + Flyway          :a2, after a1, 6d
    section Funcionalidade
    Cotação de vários passes     :a3, after a2, 5d
    section Plataforma
    Migração para Javalin        :a4, after a3, 5d
```

## Matriz de riscos

| Risco | Probabilidade | Impacto | Mitigação |
|---|---|---|---|
| Refatoração mudar um preço sem ninguém perceber | Baixa | Alto | 18 testes de caracterização escritos contra o legado antes de qualquer mudança; continuam passando sem alteração |
| Diferença de comportamento entre H2 e MySQL | Média | Médio | H2 em modo MySQL; SQL simples; `JdbcPriceDatabaseTest` cobre as três consultas. Em produção, rodar a mesma suíte contra o banco real |
| Clientes que dependiam do erro 500 ou de datas tolerantes | Baixa | Médio | Mudanças listadas no [doc 05](05-antes-e-depois.md); avisar consumidores da API antes de publicar |
| Spark sem manutenção receber uma falha de segurança | Média | Alto | Dependência isolada em `PricesApi`; migração para Javalin prevista |
| `PUT` aberto ser usado para alterar preços | Alta, se a API for exposta | Alto | Autenticação é o primeiro item dos trabalhos futuros |

## Visão de negócio

Do ponto de vista da estação de esqui, o sistema faz pouca coisa e faz certo: os preços calculados hoje são os mesmos de antes, e isso foi verificado. O ganho está no custo de mudar. No legado, qualquer ajuste de preço exigia entender uma função de 80 linhas, preparar um MySQL e testar à mão subindo o servidor. Agora uma mudança de desconto é feita em `PriceCalculator`, coberta por testes que rodam sem banco, e a integração contínua avisa se algo quebrou.

Analisamos três caminhos. Reescrever do zero traria o risco de perder regras que só existem no código, como o passe noturno gratuito sem idade. Manter como estava deixava a aplicação presa a Java 8 e a um MySQL configurado de um jeito específico. A evolução incremental, com testes antes de cada mudança, custou cerca de 46 horas e preservou o comportamento. Para um sistema desse tamanho e com essa importância para a venda de passes, é a opção viável: o investimento é pequeno, o risco foi controlado pelos testes e o próximo passo (autenticação) pode ser feito em poucas horas.
