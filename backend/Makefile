.PHONY: up down logs restart backup-db restore-db sync-pwa passwd

up:
	docker compose up -d --build

down:
	docker compose down

logs:
	docker compose logs -f --tail=100

restart:
	docker compose restart

sync-pwa:
	cd .. && ./scripts/sync_web_assets.sh

passwd:
	@echo "Creando usuarios MQTT simulator (escritura) y app_read (solo lectura)..."
	@read -p "Clave para simulator: " SIM_P; \
	read -p "Clave para app_read: " APP_P; \
	docker run --rm eclipse-mosquitto:2.0 sh -c "touch /tmp/pw && mosquitto_passwd -b /tmp/pw simulator $$SIM_P && mosquitto_passwd -b /tmp/pw app_read $$APP_P && cat /tmp/pw" > mosquitto/passwd
	@echo "OK: archivo backend/mosquitto/passwd generado."

backup-db:
	mkdir -p backups
	docker exec dti_timescaledb pg_dump -U $${PG_USER:-dti} $${PG_DB:-dti_twin} > backups/dti_twin_$$(date +%Y%m%d_%H%M%S).sql

restore-db:
	@test -n "$(FILE)" || (echo "Uso: make restore-db FILE=backups/archivo.sql" && exit 1)
	cat $(FILE) | docker exec -i dti_timescaledb psql -U $${PG_USER:-dti} -d $${PG_DB:-dti_twin}
