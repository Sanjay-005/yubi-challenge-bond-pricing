IMAGE_NAME := yubi-bond-pricing-engine

.PHONY: run test server clean

run:
	docker build -t $(IMAGE_NAME) .
	docker run --rm $(IMAGE_NAME)

test:
	docker build --target builder -t $(IMAGE_NAME)-test .

server:
	docker build -t $(IMAGE_NAME) .
	docker run --rm -p 8080:8080 $(IMAGE_NAME) --server.port=8080 --yubi.pricing.evaluation-mode=false

clean:
	rm -rf target
