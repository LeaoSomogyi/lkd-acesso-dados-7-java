# lkd-acesso-dados-7-java · Acesso a dados no MongoDB com Spring Data

[![CI](https://github.com/LeaoSomogyi/lkd-acesso-dados-7-java/actions/workflows/ci.yml/badge.svg)](https://github.com/LeaoSomogyi/lkd-acesso-dados-7-java/actions/workflows/ci.yml)

![Java 25](https://img.shields.io/badge/Java-25-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot 4.2](https://img.shields.io/badge/Spring%20Boot-4.2-6DB33F?logo=springboot&logoColor=white)
![Spring Data MongoDB 5.2](https://img.shields.io/badge/Spring%20Data%20MongoDB-5.2-6DB33F?logo=spring&logoColor=white)
![MongoDB 8](https://img.shields.io/badge/MongoDB-8-47A248?logo=mongodb&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-compose-2496ED?logo=docker&logoColor=white)
![k6](https://img.shields.io/badge/k6-load%20test-7D64FF?logo=k6&logoColor=white)
![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)

Este repositório é o **post #7** da série **"ASP.NET Core vs Spring Boot"** no LinkedIn. A ideia da série
**não é eleger um vencedor**: é mostrar, com código rodando, como cada stack resolve o mesmo problema e
onde cada uma brilha. Este é o lado **Java 25 + Spring Boot 4.2 (Spring MVC) + Spring Data MongoDB**. O repo irmão, com o
**mesmo contrato HTTP e o mesmo documento no MongoDB**, é o
[`lkd-acesso-dados-7-net`](https://github.com/LeaoSomogyi/lkd-acesso-dados-7-net) (.NET 10 + ASP.NET Core +
**MongoDB.Driver**). O índice da série e os textos dos posts ficam no
[`lkd-java-vs-net-posts`](https://github.com/LeaoSomogyi/lkd-java-vs-net-posts).

Tema deste post: **acesso a dados**. As duas stacks chegam ao mesmo comando do Mongo por caminhos bem diferentes:

- **O Spring Data** escreve o repository por você. O nome de um método vira consulta, `Pageable` vira página com total,
  `@Version` vira concorrência otimista e `@CreatedDate` vira auditoria.
- **O MongoDB.Driver do .NET** não tem repository pronto, mas o LINQ é da linguagem: campo, valor, update e até a
  agregação são conferidos pelo compilador.

---

## Sumário

1. [O que este repo demonstra](#1-o-que-este-repo-demonstra)
2. [Arquitetura](#2-arquitetura)
3. [Como rodar](#3-como-rodar)
4. [Tour pelo código](#4-tour-pelo-código)
5. [Do método à consulta](#5-do-método-à-consulta)
6. [Duas requisições, a mesma versão](#6-duas-requisições-a-mesma-versão)
7. [Por que não ler, somar e gravar?](#7-por-que-não-ler-somar-e-gravar)
8. [Pegadinhas](#8-pegadinhas)
9. [Lado a lado com o .NET](#9-lado-a-lado-com-o-net)
10. [Pronto x à mão](#10-pronto-x-à-mão)
11. [Repositórios AOT do Spring Data](#11-repositórios-aot-do-spring-data)
12. [Testes](#12-testes)
13. [Performance (k6)](#13-performance-k6)
14. [Estrutura de pastas](#14-estrutura-de-pastas)
15. [Licença](#15-licença)

---

## 1. O que este repo demonstra

1. **Repository sem implementação:** uma interface com `findTop20ByStockLessThanOrderByStockAscIdAsc` e mais nada. **Pronto no Spring.**
2. **Paginação com total:** `?page=1&size=10&sort=price,desc` chega ao controller como um objeto `Pageable`. **Pronto no Spring.**
3. **Busca dinâmica:** só os filtros informados entram na consulta, com `Criteria.where(Product::getPrice)`.
4. **Agregação** no banco com `@Aggregation`. O pipeline é texto; **no .NET ele é conferido pelo compilador.**
5. **Concorrência otimista** com `@Version`: dois PUTs com a mesma versão, um 200 e um 409. **Pronto no Spring.**
6. **Atualização atômica** de estoque com `findAndModify`, sem ler antes. Pronto nos dois.
7. **Índices declarados na entidade** (`@Indexed`) e criados no startup, iguais aos do app .NET.
8. **Auditoria:** `createdAt` e `updatedAt` preenchidos por anotação. **Pronto no Spring.**

### Endpoints

| Método | Rota | Chave | Resposta |
|---|---|---|---|
| GET | `/health` | | 200 |
| GET | `/api/products?page&size&sort` | | 200 página · 400 |
| GET | `/api/products/search?q&minPrice&maxPrice&inStock&page&size&sort` | | 200 página · 400 |
| GET | `/api/products/by-sku/{sku}` | | 200 · 404 |
| GET | `/api/products/low-stock?threshold=5` | | 200 lista, até 20 · 400 |
| GET | `/api/products/stats` | | 200 |
| GET | `/api/products/{id}` | | 200 · 404 |
| POST | `/api/products` | sim | 201 · 400 · 401 · 409 (SKU) |
| PUT | `/api/products/{id}` | sim | 200 · 400 · 401 · 404 · 409 (versão ou SKU) |
| POST | `/api/products/{id}/stock-movements` | sim | 200 · 400 · 401 · 404 · 409 (estoque) |
| DELETE | `/api/products/{id}` | sim | 204 · 401 · 404 |

As regras de validação e o formato dos erros (ProblemDetails) são os do
[post #6](https://github.com/LeaoSomogyi/lkd-validacao-erros-6-java#readme) e não são reexplicados aqui.

---

## 2. Arquitetura

```mermaid
flowchart LR
    C(["Cliente HTTP"])
    PR["PageableHandlerMethodArgumentResolver<br/><i>page, size, sort → Pageable</i>"]
    PC["ProductController"]
    PS["ProductService<br/><i>lista branca do sort · traduz exceções</i>"]

    subgraph Repo["ProductRepository (interface, sem implementação)"]
        direction TB
        CRUD["MongoRepository<br/><i>insert · save · findById · findAll(Pageable)</i>"]
        DER["Métodos derivados e @Aggregation<br/><i>o nome é a consulta</i>"]
        FRAG["ProductSearchRepositoryImpl<br/><i>search · applyStockMovement</i>"]
    end

    MT["MongoTemplate<br/><i>@Version · auditoria · conversão</i>"]
    DB[("MongoDB · lkd.products<br/>sku_unique · price_asc")]
    IDX["IndexInitializer<br/><i>lê os @Indexed no startup</i>"]

    C --> PR --> PC --> PS --> Repo --> MT --> DB
    IDX --> MT
```

O Spring Data gera um **proxy** da interface no startup e junta nele o CRUD pronto, as consultas derivadas do nome e o
**fragmento** escrito à mão (a classe com sufixo `Impl`). Para o service, é um repository só.

Nenhum `try/catch` no controller: o service troca `DuplicateKeyException` e `OptimisticLockingFailureException`, que o Spring usa
para qualquer banco, por exceções do domínio que já sabem virar 409.

### O documento (compartilhado com o .NET)

```js
{ _id: ObjectId("..."), name: "Teclado", sku: "KB-001", price: NumberDecimal("199.90"), stock: 10,
  createdAt: ISODate("..."), updatedAt: ISODate("..."), version: NumberLong(0) }
```

**Novo neste post:** `updatedAt`, `version` e o índice `price_asc` em `{ price: 1 }`.

### Documentos antigos, sem `version`

Um volume dos posts #1 a #6 tem produtos sem `version` nem `updatedAt`. Eles são lidos como `"version": 0` e `"updatedAt": null`, e a
primeira escrita cria `version: 1`. O `save()` não serve para isso: com a versão nula, ele acha que a entidade é nova e tenta um
**insert**. Por isso existe o `updateUnversioned`, que usa `findAndModify`.

---

## 3. Como rodar

**Pré-requisito: só Docker** (com Docker Compose v2). Nada de JDK ou Maven na máquina.

```bash
git clone https://github.com/LeaoSomogyi/lkd-acesso-dados-7-java.git
cd lkd-acesso-dados-7-java
docker compose up --build
```

A API sobe em **http://localhost:8081** (o repo .NET usa a 8082, então dá para rodar os dois juntos).

**Swagger UI: http://localhost:8081/swagger** (documento em
[`/openapi/v1.json`](http://localhost:8081/openapi/v1.json)). Para testar uma escrita por lá:

1. Clique em **Authorize**.
2. Informe `lkd-demo-key`, confirme em **Authorize** e feche a janela.
3. Abra `POST /api/products`, clique em **Try it out** e em **Execute** (o corpo de exemplo já vem preenchido).

| Variável | Default | Para quê |
|---|---|---|
| `MONGODB_URI` | `mongodb://localhost:27017/lkd` (no compose: `mongodb://mongo:27017/lkd`) | conexão com o Mongo |
| `APP_API_KEY` | `lkd-demo-key` | chave exigida em POST/PUT/DELETE. Vazia, o app não sobe |

Para depurar na IDE, rode `docker run --rm -p 27017:27017 mongo:8` e a classe `LkdAcessoDadosApplication` direto: este
projeto não depende de nenhum arquivo gerado pelo Maven.

### Todos os endpoints, com `curl`

```bash
BASE=http://localhost:8081
KEY='X-Api-Key: lkd-demo-key'
JSON='Content-Type: application/json'

curl -s $BASE/health                      # {"status":"UP","stack":"spring-boot-4"}

# Três produtos. Nascem com version 0 e createdAt == updatedAt
curl -s -X POST $BASE/api/products -H "$JSON" -H "$KEY" -d '{"name":"Teclado","sku":"KB-001","price":199.90,"stock":10}'
curl -s -X POST $BASE/api/products -H "$JSON" -H "$KEY" -d '{"name":"Mouse","sku":"MS-001","price":49.90,"stock":0}'
curl -s -X POST $BASE/api/products -H "$JSON" -H "$KEY" -d '{"name":"Monitor","sku":"MN-001","price":899.00,"stock":3}'

# Consultas derivadas do nome do método
curl -s $BASE/api/products/by-sku/KB-001
curl -s "$BASE/api/products/low-stock?threshold=5"
ID=$(curl -s $BASE/api/products/by-sku/KB-001 | jq -r .id)
curl -s $BASE/api/products/$ID

# Agregação
curl -s $BASE/api/products/stats
```

**Paginação.** `page` e `size` estranhos nunca dão erro; só o `sort` é conferido:

```bash
curl -s "$BASE/api/products?page=0&size=2&sort=price,desc"       # preço decrescente
curl -s "$BASE/api/products?sort=price,name,desc"                # os dois decrescentes
curl -s "$BASE/api/products?sort=price,desc&sort=name"           # preço desc, nome asc
curl -s "$BASE/api/products?size=500"                            # ajustado para 100, em silêncio
curl -s "$BASE/api/products?size=abc&page=-1"                    # size 20, page 0
curl -s "$BASE/api/products?page=9"                              # content vazio, totais corretos
curl -s "$BASE/api/products?sort=preco"                          # 400: errors.sort
curl -s "$BASE/api/products?sort=price,sideways"                 # 400: "sideways" não é direção, então é campo
```

```json
{ "content": [ { "id": "...", "name": "Monitor", "...": "..." } ],
  "page": { "size": 2, "number": 0, "totalElements": 3, "totalPages": 2 } }
```

**Busca dinâmica.** Todos os parâmetros são opcionais e se combinam:

```bash
curl -s "$BASE/api/products/search?q=TEC"                        # sem diferenciar maiúsculas
curl -s "$BASE/api/products/search?minPrice=50&maxPrice=900&inStock=true"
curl -s "$BASE/api/products/search?q=.%2A"                       # ".*" é texto, não regex: nada encontrado
curl -s "$BASE/api/products/search?minPrice=-1"                  # 400: errors.minPrice
```

**Escritas concorrentes:**

```bash
# PUT com a versão lida: 200 e version 1. Repita o MESMO comando: 409 Version conflict
curl -s -X PUT $BASE/api/products/$ID -H "$JSON" -H "$KEY" \
  -d '{"name":"Teclado 2","sku":"KB-001","price":149.90,"stock":5,"version":0}'

# Movimento de estoque: não precisa da versão, porque não depende do que o cliente leu
curl -s -X POST $BASE/api/products/$ID/stock-movements -H "$JSON" -H "$KEY" -d '{"delta":-3}'
curl -s -X POST $BASE/api/products/$ID/stock-movements -H "$JSON" -H "$KEY" -d '{"delta":-50}'   # 409: sairia da faixa

curl -si -X DELETE $BASE/api/products/$ID -H "$KEY"              # 204; repetido, 404
```

O mesmo roteiro, automatizado, está em [`scripts/smoke.sh`](scripts/smoke.sh) (idêntico ao do repo .NET):

```bash
docker compose up --build -d --wait mongo app
BASE_URL=http://localhost:8081 ./scripts/smoke.sh
```

---

## 4. Tour pelo código

Base: `src/main/java/br/com/leaosomogyi/lkd/acessodados/`.

| Peça | Arquivo | O que olhar |
|---|---|---|
| A entidade | [`domain/Product.java`](src/main/java/br/com/leaosomogyi/lkd/acessodados/domain/Product.java) | `@Version`, `@CreatedDate`, `@Indexed`: comportamento declarado ao lado do campo. |
| O repository | [`repository/ProductRepository.java`](src/main/java/br/com/leaosomogyi/lkd/acessodados/repository/ProductRepository.java) | Três assinaturas e um pipeline. Não existe classe que a implemente. |
| O fragmento | [`repository/ProductSearchRepositoryImpl.java`](src/main/java/br/com/leaosomogyi/lkd/acessodados/repository/ProductSearchRepositoryImpl.java) | A busca com `Criteria` e o movimento com `findAndModify`. |
| Escape da regex | [`repository/RegexEscaper.java`](src/main/java/br/com/leaosomogyi/lkd/acessodados/repository/RegexEscaper.java) | Por que não `Pattern.quote`. |
| Paginação | [`controller/ProductController.java`](src/main/java/br/com/leaosomogyi/lkd/acessodados/controller/ProductController.java) | Um parâmetro `Pageable` e mais nada. |
| O que falta na paginação | [`service/SortWhitelist.java`](src/main/java/br/com/leaosomogyi/lkd/acessodados/service/SortWhitelist.java) | Lista branca e desempate por `id`. |
| Concorrência otimista | [`service/ProductService.java`](src/main/java/br/com/leaosomogyi/lkd/acessodados/service/ProductService.java) | `setVersion(request.version())` + `save()`; a exceção vira 409. |
| Auditoria | [`config/AuditingConfig.java`](src/main/java/br/com/leaosomogyi/lkd/acessodados/config/AuditingConfig.java) | `@EnableMongoAuditing` e um relógio em milissegundos. |
| Índices | [`config/IndexInitializer.java`](src/main/java/br/com/leaosomogyi/lkd/acessodados/config/IndexInitializer.java) | O `IndexResolver` lê os `@Indexed`; o app aplica. |
| Decimal no banco | [`application.yml`](src/main/resources/application.yml) | `spring.data.mongodb.representation.big-decimal: decimal128`. |

---

## 5. Do método à consulta

| Método | Consulta no Mongo | Quem escreveu | No .NET |
|---|---|---|---|
| `findById(id)` | `find({ _id })` | pronto | `Find(p => p.Id == id)` |
| `findFirstBySkuOrderByIdAsc(sku)` | `find({ sku }).sort({ _id: 1 }).limit(1)` | o nome | `Find(p => p.Sku == sku)` |
| `findTop20ByStockLessThan`<br/>`OrderByStockAscIdAsc(n)` | `find({ stock: { $lt: n } })`<br/>`.sort({ stock: 1, _id: 1 }).limit(20)` | o nome | `Find(p => p.Stock < n)` + `Sort` + `Limit` |
| `deleteProductById(id)` | `deleteMany({ _id })`, devolvendo o total | o nome | `DeleteOneAsync(p => p.Id == id)` |
| `findAll(pageable)` | `count({})` e depois `find({}).sort().skip().limit()` | pronto | `Find` + `CountDocumentsAsync` |
| `search(filter, pageable)` | `find({ name: /q/i, price: { $gte, $lte }, stock: ... })` e, só se preciso, o `count` | `Criteria`, à mão | `Builders<Product>.Filter` |
| `stats()` | `aggregate([ { $group }, { $project } ])` | `@Aggregation`, em texto | LINQ `GroupBy` |
| `insert(product)` | `insertOne({ ..., version: 0 })` | pronto | `InsertOneAsync` |
| `save(product)` | `replaceOne({ _id, version: v }, { ..., version: v + 1 })` | pronto | `FindOneAndUpdateAsync` com filtro por versão |
| `applyStockMovement(id, d)` | `findOneAndUpdate({ _id, stock: { $gte, $lte } }, { $inc: { stock: d, version: 1 }, $set: { updatedAt } })` | `Update`, à mão | `FindOneAndUpdateAsync` |

O teste [`GeneratedQueriesTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/repository/GeneratedQueriesTest.java) confere
esta tabela: o Spring Data de verdade roda sobre um driver de mentira, que anota os comandos.

**Para ver as consultas no log:**

```bash
docker compose stop app
docker compose run --rm --service-ports -e LOGGING_LEVEL_ORG_SPRINGFRAMEWORK_DATA_MONGODB_CORE=DEBUG app
```

A variável aponta para o **pacote**: nome de classe não funciona por variável de ambiente, porque o Boot converte tudo para
minúsculas. Na IDE, dá para ser mais específico no `application.yml`
(`org.springframework.data.mongodb.core.MongoTemplate: DEBUG`). Um movimento de estoque aparece assim:

```text
findAndModify using query: { "_id" : {...}, "stock" : { "$gte" : 3, "$lte" : 100003}} ...
  and update: { "$inc" : { "stock" : -3, "version" : 1}, "$set" : { "updatedAt" : {...}}} in collection: products
```

---

## 6. Duas requisições, a mesma versão

Ana e Bia abrem o mesmo produto, as duas veem `version: 0`, e as duas salvam. Sem controle, a segunda apagaria a alteração da
primeira sem ninguém perceber.

```mermaid
sequenceDiagram
    autonumber
    participant A as Ana
    participant B as Bia
    participant S as ProductService
    participant M as MongoDB

    A->>S: PUT com version 0
    B->>S: PUT com version 0
    S->>M: replaceOne com filtro _id e version 0 (Ana)
    M-->>S: 1 documento alterado, agora na version 1
    S-->>A: 200 com version 1
    S->>M: replaceOne com filtro _id e version 0 (Bia)
    M-->>S: 0 documentos: ninguém mais está na version 0
    Note over S: OptimisticLockingFailureException<br/>vira VersionConflictException
    S-->>B: 409 Version conflict, expectedVersion 0
    Note over B: relê o produto e decide o que fazer
```

No código, é isto:

```java
product.setVersion(request.version());   // a versão que o CLIENTE leu, não a que está no banco agora
return repository.save(product);         // filtra, incrementa e lança a exceção se nada casou
```

A evolução natural seria usar os headers do HTTP: `ETag: "0"` na leitura, `If-Match: "0"` na escrita e 412 no conflito. Aqui a versão
vai no corpo para deixar o mecanismo à vista.

---

## 7. Por que não ler, somar e gravar?

Porque entre o ler e o gravar cabe outra requisição:

```mermaid
sequenceDiagram
    participant X as Venda de 3
    participant M as Estoque no MongoDB
    participant Y as Entrada de 2

    rect rgba(220, 80, 80, 0.12)
        Note over X,Y: Ler, somar e gravar: uma alteração se perde
        X->>M: lê 10
        Y->>M: lê 10
        X->>M: grava 7
        Y->>M: grava 12
        Note over M: ficou 12, o certo era 9
    end
    rect rgba(80, 160, 80, 0.12)
        Note over X,Y: findAndModify: o Mongo faz a conta
        X->>M: soma -3, se o resultado ficar em 0..100000
        M-->>X: 7
        Y->>M: soma 2, se o resultado ficar em 0..100000
        M-->>Y: 9
        Note over M: ficou 9
    end
```

A condição vai no **filtro** (`stock >= 3` para uma saída de 3), e o Mongo confere e altera o documento numa operação só. Se nada
casou, uma leitura extra descobre se o caso é 404 ou 409.

**`@Version` ou `$inc`?** Depende do que a escrita precisa saber. Editar um cadastro depende do que a pessoa viu na tela: versão.
Somar ao estoque não depende: `$inc`, sem conflito e sem repetição. O k6 usa isso como prova: 50 usuários fazem +1 e -1 nos mesmos cinco
produtos, e o teste reprova se o estoque final for diferente do inicial.

**O detalhe do Spring Data:** o `Update` deste repo só cita `stock` e `updatedAt`. O `$inc` da `version` é acrescentado sozinho,
porque a entidade tem `@Version`. Já o `updatedAt` é à mão: a auditoria age sobre entidades salvas, e aqui não há entidade.

---

## 8. Pegadinhas

1. **`BigDecimal` sem representação definida.** Desde o Spring Data MongoDB 5, o padrão é `UNSPECIFIED`. O
   `@Field(targetType = DECIMAL128)` resolve o campo anotado, inclusive nos valores de consulta sobre ele; qualquer outro `BigDecimal`
   depende de `spring.data.mongodb.representation.big-decimal: decimal128`.
2. **`save()` com `version` nula é um INSERT.** Para o Spring Data, versão nula significa entidade nova. Num documento antigo, o
   resultado seria chave duplicada em `_id`.
3. **`Long`, e não `long`, no `@Version`.** Com o primitivo, o zero significa "nova", e a contagem começa em 1. O contrato aqui começa em 0.
4. **`findAndModify` incrementa a `version`, mas não a confere** nem atualiza o `@LastModifiedDate`. A proteção tem de estar no filtro.
5. **Dois limites no mesmo campo:** `.and(Product::getPrice)` duas vezes lança `InvalidMongoDbApiUsageException`. O `gte` e o `lte`
   vão encadeados no mesmo critério.
6. **`findAll(Pageable)` sempre executa o `count`**, mesmo quando a página veio incompleta e o total já é conhecido. Quem pula é o
   `PageableExecutionUtils`, usado na busca.
7. **`max-page-size` ajusta em silêncio**, sem 400. O padrão do Boot é 2000; aqui é 100.
8. **O `Pageable` aceita qualquer campo no `sort`.** Um nome errado ordena por um campo inexistente, sem erro. Daí a lista branca. Ele
   também aceita `sort=name,asc,ignorecase`, que o Spring Data MongoDB recusa com uma exceção; a lista trata como campo desconhecido.
9. **O resolver decodifica o `sort` duas vezes.** `sort=price%252Cdesc` funciona, e um `%` solto (`sort=%25`) lança
   `IllegalArgumentException` antes de chegar ao controller: **500**. É um limite conhecido deste repo.
10. **Paginação sem desempate repete itens.** Com `sort=price` e preços iguais, a ordem pode mudar entre duas consultas. O service
    acrescenta `id` no fim; o Spring não faz isso sozinho.
11. **`Optional<Product> findBySku` pode dar 500.** Se houver dois documentos com o mesmo SKU (volume antigo, sem o índice único), ele lança
    `IncorrectResultSizeDataAccessException`. O `findFirstBy...` põe `limit(1)`.
12. **`@EnableMongoAuditing` fora da classe `*Application`.** Na classe principal, todo `@WebMvcTest` tentaria montar a auditoria sem o
    mapeamento do Mongo, e o contexto não subiria.
13. **O BSON date só guarda milissegundos.** Sem truncar, o `createdAt` do POST teria mais casas do que o do GET.
14. **Índices com definição idêntica nos dois apps.** Mesmo nome com opções diferentes é `IndexOptionsConflict`, e o app que subir depois cai.
15. **Ordenação de texto é binária:** `Monitor` vem antes de `cabo`. Mudar isso exige *collation*, nos dois lados.

---

## 9. Lado a lado com o .NET

| Assunto | Spring Data (este repo) | MongoDB.Driver |
|---|---|---|
| Repository | `MongoRepository<T, ID>` | à mão: `IProductRepository` + `IMongoCollection<T>` |
| Consulta simples | método derivado do nome | `Find(p => ...)` |
| Consulta declarada | `@Query` / `@Aggregation`, em texto | LINQ / `Builders<T>`, tipado |
| Acesso de baixo nível | `MongoTemplate` | `IMongoCollection<T>` |
| Filtro dinâmico | `Criteria` / `Query` | `FilterDefinition<T>` / `IQueryable<T>` |
| Update | `Update` | `UpdateDefinition<T>` |
| Alterar e devolver | `findAndModify` + `FindAndModifyOptions.returnNew` | `FindOneAndUpdateAsync` + `ReturnDocument.After` |
| Paginação | `Pageable` / `Page` / `PagedModel` | à mão: `PageRequestParser` / `PagedResponse<T>` |
| Concorrência otimista | `@Version` + `OptimisticLockingFailureException` | à mão: filtro por versão |
| Auditoria | `@CreatedDate` / `@LastModifiedDate` + `@EnableMongoAuditing` | à mão: `TimeProvider` |
| Índices | `@Indexed` + `IndexResolver` | `CreateIndexModel<T>` + `IndexKeys` |
| Mapeamento | `MappingMongoConverter` / `@Field` | `BsonClassMap` / `[BsonElement]` / conventions |
| Chave duplicada | `DuplicateKeyException`, traduzida | exceções do driver + código 11000 |
| Método customizado | fragmento com sufixo `Impl` | não precisa: a classe já é sua |
| Consulta tipada | `Product::getPrice` (nome); Querydsl (nome e valor) | LINQ |
| Ver as consultas | `MongoTemplate` em DEBUG | `CommandStartedEvent` |

---

## 10. Pronto x à mão

### O que o Spring tem pronto

- **Paginação:** o resolver do `Pageable`, o teto do `size`, o `Page<T>` com total e o `PagedModel` no JSON.
- **Concorrência otimista:** uma anotação na entidade.
- **Consultas derivadas do nome**, conferidas no startup: `findByStokc` derruba o contexto, e não uma requisição.
- **Auditoria:** duas anotações e um `@EnableMongoAuditing`.

O repo irmão escreve essas quatro peças: veja **"O que o .NET não tem pronto (e tudo bem)"** no
[README dele](https://github.com/LeaoSomogyi/lkd-acesso-dados-7-net#readme).

### O que o Spring não tem pronto (e tudo bem)

**O nome do campo já é tipado.** Desde o Spring Data 4.1, `Criteria.where(Product::getPrice)`, `new Update().inc(Product::getStock, n)` e
`Sort.by(Product::getId)` não compilam com um getter que não existe. Duas coisas continuam só no .NET:

- **O valor.** `gte(Object)` aceita qualquer coisa. `Criteria.where(Product::getStock).gte("dez")` compila, vai para o Mongo e volta vazio; com
  o `price`, que tem `targetType`, a conversão falha, mas só em execução. À mão: a assinatura do fragmento recebe um
  [`ProductFilter`](src/main/java/br/com/leaosomogyi/lkd/acessodados/repository/ProductFilter.java) com `BigDecimal`. O
  [`QueryValueTypeIsNotCheckedTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/repository/QueryValueTypeIsNotCheckedTest.java) mostra os dois casos.
- **A agregação.** O pipeline do `stats()` é texto, com nomes BSON:

  ```java
  @Aggregation(pipeline = { "{ $group: { _id: null, avgPrice: { $avg: '$price' }, ... } }", ... })
  ```

  Renomear `price` na entidade deixaria a média nula, sem erro. À mão: o
  [`StatsPipelineFieldsTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/repository/StatsPipelineFieldsTest.java) extrai cada `'$campo'`
  do pipeline e confere se ele existe em `Product`.

**E o Querydsl?** É o passo seguinte para quem quer tudo tipado no Spring Data: um processador de anotações gera uma classe `QProduct` no build, e
`product.price.goe(min)` confere o nome e o valor. O custo é mais um plugin no build. Este repo só cita.

---

## 11. Repositórios AOT do Spring Data

Por padrão, o Spring Data lê os nomes dos métodos e monta o proxy por reflexão, a cada startup. Com o processamento AOT do Spring ligado no
build, ele pode gerar **código-fonte** para as consultas conhecidas: métodos derivados (`find`, `count`, `exists`, `delete`), `@Query` e
`@Aggregation`. O startup fica mais leve, e dá para abrir e depurar a consulta gerada. Os métodos herdados (`save`, `findById`) e os fragmentos
continuam como estão.

Este repo **não** liga o AOT, para mostrar o caminho mais comum. A documentação está em
[Ahead of Time Optimizations](https://docs.spring.io/spring-data/mongodb/reference/mongodb/aot.html).

---

## 12. Testes

```bash
mvn verify      # precisa do JDK 25
```

Sem JDK na máquina:

```bash
docker run --rm -v "$PWD":/app -w /app maven:3.9-eclipse-temurin-25 mvn -B verify
```

Nenhum teste precisa do Mongo. Os da API usam o contexto inteiro com um repository em memória e o relógio parado. Os do repository fazem o
contrário: o **Spring Data de verdade** sobre um driver de mentira
([`RecordingMongo`](src/test/java/br/com/leaosomogyi/lkd/acessodados/support/RecordingMongo.java)), que anota cada comando.

| Teste | O que confere |
|---|---|
| [`PaginationApiTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/PaginationApiTest.java) | A tabela de `page`, `size` e `sort`, com os mesmos casos do parser do .NET, a lista branca e o desempate. |
| [`SearchApiTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/SearchApiTest.java) | Os parâmetros da busca e os seus erros. |
| [`OptimisticLockingApiTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/OptimisticLockingApiTest.java) | 200, 409, a ordem 400 → 404 → 409 e os documentos sem `version`. |
| [`StockMovementApiTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/StockMovementApiTest.java) | 200, 409 com `stock` e `delta`, 404 e 400. |
| [`ProductApiTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/ProductApiTest.java) | CRUD, `by-sku`, `low-stock`, `stats`, rotas literais e o 401 nas quatro escritas. |
| [`GeneratedQueriesTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/repository/GeneratedQueriesTest.java) | O que cada método manda ao driver, e quando o `count` é pulado. |
| [`VersionAndAuditingTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/repository/VersionAndAuditingTest.java) | O documento gravado, o filtro por versão, as datas e o `save()` que vira insert. |
| [`FindAndModifyBumpsVersionTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/repository/FindAndModifyBumpsVersionTest.java) | O `$inc` da versão que ninguém escreveu. |
| [`SearchCriteriaTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/repository/SearchCriteriaTest.java) | O filtro em BSON, com `Decimal128`. |
| [`RegexEscaperTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/repository/RegexEscaperTest.java) | A mesma tabela de escape do .NET. |
| [`DerivedQueriesParseTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/repository/DerivedQueriesParseTest.java) | Cada nome de método é uma consulta válida; um nome errado falha. |
| [`StatsPipelineFieldsTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/repository/StatsPipelineFieldsTest.java) | O guarda da agregação em texto. |
| [`QueryValueTypeIsNotCheckedTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/repository/QueryValueTypeIsNotCheckedTest.java), [`MisspelledFieldIsNotCaughtTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/repository/MisspelledFieldIsNotCaughtTest.java) | O que o compilador não pega. |
| [`IndexInitializerTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/config/IndexInitializerTest.java) | Os dois índices, sem opções a mais, e o que derruba (ou não) o startup. |
| [`WebSliceTest`](src/test/java/br/com/leaosomogyi/lkd/acessodados/WebSliceTest.java) | O `@WebMvcTest` sobe sem nada do Mongo. |

Validação, erros do framework, configuração e OpenAPI continuam cobertos pelos testes que vieram do post #6. O que depende do banco
(índice único, atomicidade, `$round`, documento antigo) é conferido no Docker, pelo smoke test e pelo CI.

---

## 13. Performance (k6)

A pergunta deste post: **quanto custa cada forma de acessar os dados?** O [`perf/load.js`](perf/load.js) (idêntico ao do repo .NET) roda 50
usuários por 30 segundos:

| Endpoint no resultado | O que mede |
|---|---|
| `page` | página ordenada por preço: `find` com `skip` e `limit`, mais o `count` |
| `search` | filtro dinâmico com regex |
| `get` | busca por `_id`: a linha de base |
| `stats` | agregação na coleção inteira |
| `move` | +1 e depois -1 de estoque em 5 produtos disputados |

```bash
docker compose up --build -d --wait mongo app
docker compose --profile perf run --rm k6       # 1ª rodada: inclui o aquecimento da JVM
docker compose --profile perf run --rm k6       # 2ª rodada: JIT quente
```

No fim, o script relê os 5 produtos: se o estoque não voltou ao valor inicial, a atualização não foi atômica e o teste reprova
(`stock_drift`). O resumo vai para `perf/results/summary-spring-boot-4.json`.

NÃO é benchmark definitivo de Java vs .NET. Rode na mesma máquina, um app por vez, com os mesmos limites (`cpus: "2"`,
`mem_limit: 1g`), e compare fria com fria e quente com quente. O `stats` varre a coleção inteira, então use `docker compose down -v` entre as
rodadas: com o volume acumulado, ele fica mais lento a cada vez.

**O container usa o G1 explicitamente** (`-XX:+UseG1GC` no [`Dockerfile`](Dockerfile)): com 2 CPUs e 1 GB, a JVM escolheria o
SerialGC sozinha. A medição que motivou a escolha está em
[`posts/04-mapeamento`](https://github.com/LeaoSomogyi/lkd-java-vs-net-posts/tree/main/posts/04-mapeamento). O app loga o heap
máximo e os coletores no startup, e o CI confere.

### Resultados

| Rodada | req/s (mín–máx) | p50 | p95 | p99 | p95 por operação (página / busca / get / stats / movimento) |
|---|---|---|---|---|---|
| Fria (mediana usada no artigo) | 1.957 (1.647–2.076) | 6,2 ms | 92,2 ms | 190,2 ms | 87,7 / 89,2 / 79,4 / 187,9 / 81,1 ms |
| Quente | 7.554 (7.262–7.770) | 4,1 ms | 23,7 ms | 59,0 ms | 24,9 / 27,6 / 15,9 / 37,2 / 10,5 ms |

Medianas das rodadas 2 a 5 (5 rodadas, `down -v` entre elas; a quente é a segunda carga no mesmo container), 25/12/2026, Apple M5 **na bateria**, Docker 29.9.3, k6 v2.4.0, 2 CPUs e 1 GB por app, Java 25.0.5 (G1) e Spring Boot 4.2.1. Estoque dos 5 produtos disputados de volta a 100 em todas as cargas, sem erro HTTP.

---

## 14. Estrutura de pastas

```text
lkd-acesso-dados-7-java/
├── pom.xml
├── src/main/java/br/com/leaosomogyi/lkd/acessodados/
│   ├── config/         # AuditingConfig, IndexInitializer, MongoConfig, AppProperties, OpenApiConfig, WebConfig
│   ├── controller/     # ProductController, HealthController
│   ├── domain/         # Product (@Version, @Indexed, auditoria), ProductStats e as exceções que viram 400, 404 e 409
│   ├── dto/            # ProductRequest, ProductUpdateRequest (com version), StockMovementRequest, ProductResponse
│   ├── repository/     # ProductRepository (interface), ProductSearchRepository(Impl), ProductFilter, RegexEscaper
│   ├── service/        # ProductService, SortWhitelist, RuntimeSettingsLogger
│   ├── validation/     # BigDecimalDigitsValidator (post #6)
│   └── web/            # ApiExceptionHandler, ApiKeyInterceptor, CorrelationIdFilter (post #6)
├── src/main/resources/application.yml
├── src/test/java/...
├── scripts/smoke.sh    # contrato HTTP (idêntico ao do repo .NET)
├── perf/
│   ├── load.js         # script k6 (idêntico ao do repo .NET)
│   └── results/
├── Dockerfile          # multi-stage, G1 fixo
├── docker-compose.yml  # mongo:8 + app (8081) + k6 (profile "perf")
└── .github/workflows/ci.yml   # mvn verify; smoke no Docker, índices, tipos BSON e documento antigo conferidos
```

---

## 15. Licença

Distribuído sob a licença **MIT**. Veja [`LICENSE`](LICENSE).

Feito por **Leão Somogyi** ([@LeaoSomogyi](https://github.com/LeaoSomogyi)) como parte da série *ASP.NET Core vs Spring Boot*.
