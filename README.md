# Bairro Solar — Trabalho Prático 2 (Design de Software)

Sistema orientado a eventos (EDA) com triagem baseada em IA para gestão de uma comunidade de energia renovável (3 ruas, 12 telhados, 20 casas).

## Arquitetura e Serviços

Seis serviços independentes (`roof`, `house`, `excess`, `triagem`, `logger`, `operational`) + `simulator`, cada um no seu contentor Docker com a sua própria base de dados SQLite (`/data/<serviço>.db`), comunicando exclusivamente via RabbitMQ (`arquiterua.events`, exchange `topic`).

## Como Correr

### 1. Arrancar todo o sistema (Docker Compose)
```bash
mvn test
docker compose down
docker volume rm ds_roof-data ds_house-data ds_excess-data ds_triagem-data ds_logger-data ds_operational-data ds_simulator-data
docker compose up -d --build
sleep 45
docker compose logs simulator excess roof triagem operational
```

Caso haja problemas com o .sh, temos este comando especifico:
```bash
chmod +x tests/run.sh
```


## Ferramentas e modelos
Modelos usados para gerar arquitetura: 
- Claude
- Google AIstudio

Ferramenta de AI usada:
- Ollama (triagem)