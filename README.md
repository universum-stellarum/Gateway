# Polaris

> **Polaris**, a Estrela Polar, fica quase exatamente sobre o polo celeste norte, por isso
> parece quase parada enquanto o resto do céu gira ao seu redor. Navegadores a usam como
> referência de norte há séculos. Está a cerca de 430 anos-luz da Terra e é uma estrela
> pulsante do tipo Cefeida, cujo brilho varia pouco e de forma regular.

Gateway da API Universum, com Java 21 e Spring Cloud Gateway. Encaminha autenticação e
usuários ao Antares e valida os access tokens JWT pelas chaves públicas do serviço.

## Ambientes e Config Server

As variáveis `APP_ENV` e `CONFIG_SERVER_URL` são obrigatórias, sem valores de fallback.
Use `APP_ENV=dev` ou `APP_ENV=prod`.
O Polaris segue o bootstrap do Antares: Spring Cloud Config Client, perfil selecionado
por `APP_ENV` e import obrigatório do Config Server.

| `APP_ENV` | Configuração consultada | Domínio público | Rede interna |
| --- | --- | --- | --- |
| `dev` | `http://config-server.service.internal/gateway/dev` | `development.universum.api.br` | `universum-dev` |
| `prod` | `http://config-server.service.internal/gateway/prod` | `production.universum.api.br` | `universum-prod` |

`src/main/resources/application.yaml` contém somente o bootstrap: nome `gateway`, perfil
e endereço do Config Server. Porta, rotas, validação do JWT, origens CORS e timeouts HTTP vêm
do Config Server. Não há perfil padrão de produção.
Para iniciar, defina no IntelliJ ou no Environment do Dokploy:

```dotenv
APP_ENV=dev
CONFIG_SERVER_URL=http://config-server.service.internal
```

Para produção, use `APP_ENV=prod`. A aplicação não lê arquivos `.env`: as variáveis precisam
estar no ambiente do processo (Environment no Dokploy ou na configuração de execução do IntelliJ).

Defina `CONFIG_SERVER_URL` com a URL base, como `http://config-server.service.internal`
ou `http://localhost:8888` para um servidor local.
Não inclua `/gateway/dev/dev` ou `/gateway/prod/prod` nessa variável:
o cliente Spring monta o caminho usando o nome da aplicação e o perfil.
O hostname deve resolver e estar acessível a partir do processo/container do Polaris.

O import remoto não usa `optional:`. Se o servidor estiver indisponível, a inicialização
falha. Após alterar a configuração remota, reinicie o Polaris para recarregar os valores;
não há atualização automática por Cloud Bus ou endpoint de refresh.

## Configuração no Config Server

As configurações do gateway ficam no projeto do Config Server, em
`src/main/resources/configurations`. O arquivo sem perfil é a base, com os valores de dev, e o
arquivo `-prod` só sobrescreve o que muda em produção. Em prod, o servidor devolve os quatro
arquivos, do mais prioritário para o menos:

| Arquivo | Conteúdo |
| --- | --- |
| `gateway-prod.yaml` | O que muda no gateway em produção: origens CORS e o JWKS pela rede interna |
| `application-prod.yaml` | O que muda em produção para todos os serviços: domínio da validação do JWT e endereços públicos |
| `gateway.yaml` | Base do gateway (dev): porta, rotas, timeouts, CORS e o JWKS pela rede interna |
| `application.yaml` | Base de todos os serviços (dev): validação do JWT (`jwk-set-uri`, `issuer-uri`, `audiences`) e endereços públicos |

Em dev, só os dois últimos existem. A linha do JWKS interno se repete em `gateway-prod.yaml`
porque `application-prod.yaml` tem prioridade sobre `gateway.yaml`.
[examples/config-repo](examples/config-repo) tem uma cópia desses arquivos, usada pelos testes.
A aplicação não os carrega como fallback local. Os arquivos não contêm credenciais: o Polaris
valida JWTs com as chaves públicas do Antares.

O access token é validado pelo decodificador do próprio Spring Boot, a partir de
`spring.security.oauth2.resourceserver.jwt.*`: assinatura, expiração, emissor (`issuer-uri`) e
público (`audiences`). Os mesmos valores servem a todos os serviços que validam tokens, e o
Antares emite os tokens com eles.

Mantenha `server.port: 8080`: Compose, healthcheck da imagem e domínio no Dokploy usam essa
porta interna. Se decidir mudar a porta, ajuste também esses itens.
## Comunicação por aliases de rede

O gateway e os serviços de cada ambiente devem entrar na mesma rede Docker. O gateway é o
único que usa os aliases dos containers: cada rota aponta para o seu em `gateway.yaml`.

```yaml
gateway:
  routes:
    identity: http://identity:8080
    storage: http://storage:8080
```

O JWKS usa `${gateway.routes.identity}/.well-known/jwks.json`, em `gateway.yaml` e `gateway-prod.yaml`: o gateway busca a chave
direto no Antares, pela rede interna, em vez do endereço público comum aos demais serviços.

Os serviços nunca chamam uns aos outros pelo alias: usam a URI pública de
`universum.services.<serviço>.url`, definida no `application.yaml` compartilhado (e em `application-prod.yaml` para produção)
(por exemplo `https://development.universum.api.br/storage`), para que toda chamada passe
pelo gateway. Os mesmos valores funcionam no servidor e na máquina local.
O alias resolve para a instância de desenvolvimento em `universum-dev` e para a instância
de produção em `universum-prod`. Mantenha cada instância somente na rede do seu ambiente.
Os nomes de containers gerados pelo Dokploy podem mudar; as URLs usam o alias estável.

## Dokploy

Crie as redes compartilhadas uma vez no servidor, caso ainda não existam:

```sh
docker network create universum-dev
docker network create universum-prod
```

1. Publique as mudanças de configuração no Config Server antes do deploy do gateway.
2. Crie uma aplicação Docker Compose do Polaris por ambiente usando [compose.yaml](compose.yaml).
3. Defina `APP_ENV=dev` ou `APP_ENV=prod` e `CONFIG_SERVER_URL=http://config-server.service.internal`
   no Environment e remova as antigas variáveis de configuração do gateway.
4. Configure o domínio do ambiente no serviço `polaris`, porta `8080`, com HTTPS.
5. Confira no Preview Compose a rede `universum-dev` ou `universum-prod`, o alias `antares`
   no serviço de identidade e o acesso ao hostname `config-server.service.internal`.
6. Faça o deploy e confira `/actuator/health` pelo domínio do ambiente.

O Dokploy gerencia a rede de ingresso do Traefik e pode adicionar uma rede própria.
Ela pode coexistir com a rede `universum-*` usada na comunicação entre serviços.
O Compose não fixa o nome da rede do Traefik nem publica a porta no host.

É possível validar o Compose sem iniciar serviços:

```sh
docker compose --env-file .env.example config --quiet
APP_ENV=prod docker compose --env-file .env.example config --quiet
```

No PowerShell, defina `$env:APP_ENV='prod'` antes do segundo comando.

## Rotas e autenticação

O Polaris encaminha `/api/v1/auth/**`, `/api/v1/users/**` e `/.well-known/jwks.json`
ao Antares. Os endpoints POST públicos (login, refresh e logout) ficam fixos em `SecurityConfig`.
As demais rotas de API exigem JWT válido, com assinatura, expiração, emissor e público do ambiente.
`GET /actuator/health` é público; os demais caminhos do Actuator são bloqueados.

Login, refresh e logout podem ser encaminhados mesmo com um access token expirado.
O Antares valida as credenciais dessas operações. O refresh token é enviado em JSON;
o frontend deve substituir os dois tokens retornados na renovação.

## Validação

```sh
./mvnw clean verify
docker build -t universum/polaris:validation .
```

No Windows, use `mvnw.cmd` para os comandos Maven.
Os testes de configuração usam um servidor HTTP local com o contrato do Config Server,
servindo os YAMLs de `examples/config-repo` na mesma ordem do servidor real, e verificam a seleção de ambiente e a
falha quando o servidor está indisponível. Os testes de rotas usam configuração isolada,
um upstream HTTP de teste e JWTs reais. Não dependem do Config Server ou Antares externos.

Referência: [Spring Cloud Config Client](https://docs.spring.io/spring-cloud-config/reference/client.html).

## Licença

Este projeto é distribuído sob a [licença MIT](LICENSE).
