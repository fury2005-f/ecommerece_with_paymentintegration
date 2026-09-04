# Thin wrapper around docker compose. See run.sh / run.ps1 for the same actions.
.PHONY: up core seed down logs ps build test

up:            ## full stack + seed
	./run.sh up

core:          ## infra + 3 backends only (low RAM)
	./run.sh core

seed:          ## (re)run the seed endpoints
	./run.sh seed

down:          ## stop + remove everything
	./run.sh down

logs:          ## tail all logs
	docker compose logs -f

ps:            ## container status
	docker compose ps

build:         ## build all images without starting
	docker compose --profile full build

test:          ## run backend unit tests (needs local JDK 21+)
	cd bank-payment-service && ./mvnw -q test
	cd ecommerce-service && ./mvnw -q test
	cd paysave/backend && ./mvnw -q test

qa:            ## end-to-end scenarios + load test against a running stack (needs node)
	node infra/qa/e2e.mjs
	node infra/qa/loadtest.mjs
