.PHONY: run test serve bench

run:
	docker build -t yubi-bond .
	docker run --rm yubi-bond

test:
	docker build --target test -t yubi-bond-test .

serve:
	docker build -t yubi-bond .
	docker run --rm -p 8080:8080 yubi-bond --server
bench:
	docker build -t yubi-bond .
	docker run --rm yubi-bond --benchmark