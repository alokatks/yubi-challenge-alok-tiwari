IMAGE_NAME := yubi-bond-pricing:1.0.0

.PHONY: build run test bench wordcount

build:
	docker build -t $(IMAGE_NAME) .

run: build
	docker run --rm $(IMAGE_NAME) cli

test:
	mvn -B test

bench:
	mvn -B package -DskipTests
	java -jar target/bond-pricing-engine.jar bench

wordcount:
	@wc -w SUBMISSION.md | awk '{ if ($$1 > 800) { printf "ERROR: SUBMISSION.md has %d words (limit 800)\n", $$1; exit 1 } else { printf "OK: SUBMISSION.md has %d words (limit 800)\n", $$1 } }'
