-include deploy.local.mk
SERVER_HOST ?= pi@raspberrypi.local
SERVER_PORT ?= 8080
REMOTE_DIR  ?= /tmp/home-server-deploy
DIST_TAR    := server/build/distributions/home-server-1.0.0.tar
SSH         := ssh $(SERVER_HOST)
HOST        := $(lastword $(subst @, ,$(SERVER_HOST)))

.PHONY: build deploy deploy-only health status logs restart token

build:
	./gradlew :server:distTar

deploy: build deploy-only

deploy-only:
	@test -f $(DIST_TAR) || { echo "Paket fehlt: erst 'make build'" >&2; exit 1; }
	$(SSH) 'rm -rf $(REMOTE_DIR) && mkdir -p $(REMOTE_DIR)'
	scp -q $(DIST_TAR) $(SERVER_HOST):$(REMOTE_DIR)/
	scp -q -r deploy $(SERVER_HOST):$(REMOTE_DIR)/
	$(SSH) 'sudo bash $(REMOTE_DIR)/deploy/install.sh $(REMOTE_DIR)/$(notdir $(DIST_TAR)) && rm -rf $(REMOTE_DIR)'
	@$(MAKE) --no-print-directory health

health:
	@host=$(HOST); \
	for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do \
	  if curl -fsS --max-time 3 http://$$host:$(SERVER_PORT)/health; then echo; echo "Server erreichbar: http://$$host:$(SERVER_PORT)"; exit 0; fi; \
	  sleep 2; \
	done; \
	echo "Server antwortet nicht" >&2; exit 1

status:
	$(SSH) 'systemctl status home-server --no-pager'

logs:
	$(SSH) 'journalctl -u home-server -n 100 -f --no-pager'

restart:
	$(SSH) 'sudo systemctl restart home-server'

token:
	@$(SSH) 'sudo cat /var/lib/home-server/api-token'
