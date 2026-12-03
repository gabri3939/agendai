#!/usr/bin/env python3
"""
Contas e negócio de DEMONSTRAÇÃO, somente para desenvolvimento local.

Cria, pela API real (as mesmas validações de um usuário comum):
  - uma administradora dona da "Barbearia Navalha de Ouro" (serviços, equipe, horários);
  - uma profissional vinculada ao perfil "Ana Ribeiro", por convite;
  - um cliente com agendamentos futuros;
  - 30 dias de histórico para o painel (infra/dev/demo-data.sql).

Uso, com o stack no ar (docker compose up -d):
    python infra/dev/demo_accounts.py

Variáveis opcionais: DEMO_PASSWORD, WEB_URL (padrão http://localhost:8088),
MAILPIT_URL (padrão http://localhost:8025). Pode rodar de novo: o que já
existe é reaproveitado.

ATENÇÃO: as credenciais abaixo são públicas (estão no repositório). Servem só
para o banco local de desenvolvimento. Nunca crie essas contas em produção.
"""
import json
import os
import re
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from datetime import date, timedelta

WEB = os.environ.get("WEB_URL", "http://localhost:8088").rstrip("/")
MAILPIT = os.environ.get("MAILPIT_URL", "http://localhost:8025").rstrip("/")
PASSWORD = os.environ.get("DEMO_PASSWORD", "Agenda-Demo-2026!")

ADMIN = {"email": "admin@exemplo.com", "fullName": "Carla Mendes", "phone": "11987650001"}
PRO = {"email": "profissional@exemplo.com", "fullName": "Ana Ribeiro", "phone": "11987650002"}
CLIENT = {"email": "cliente@exemplo.com", "fullName": "Lucas Andrade", "phone": "11987650003"}

BUSINESS = {
    "name": "Barbearia Navalha de Ouro",
    "category": "BARBERSHOP",
    "description": "Cortes clássicos e modernos, barba na navalha e um café enquanto você espera.",
    "phone": "1932345678",
    "addressStreet": "Rua Barão de Jaguara",
    "addressNumber": "1200",
    "district": "Centro",
    "city": "Campinas",
    "state": "SP",
    "postalCode": "13015002",
}
SERVICES = [
    {"name": "Corte masculino", "priceCents": 4500, "durationMinutes": 30, "description": "Tesoura e máquina, com lavagem."},
    {"name": "Barba completa", "priceCents": 3500, "durationMinutes": 30, "description": "Toalha quente e navalha."},
    {"name": "Corte e barba", "priceCents": 7000, "durationMinutes": 60, "description": "O combo completo."},
    {"name": "Sobrancelha", "priceCents": 2000, "durationMinutes": 15, "description": "Acabamento na navalha."},
]
PROFESSIONALS = [
    {"name": "Ana Ribeiro", "specialty": "Cortes clássicos", "bio": "Doze anos de tesoura e degradê."},
    {"name": "Bruno Costa", "specialty": "Barba e navalha", "bio": "Especialista em barboterapia."},
]


class Session:
    """Cliente HTTP com cookies e CSRF, como o navegador."""

    def __init__(self):
        self.cookies = {}

    def request(self, method, path, body=None, headers=None, ok=(200, 201, 202, 204)):
        if method != "GET" and "XSRF-TOKEN" not in self.cookies:
            self.request("GET", "/api/v1/auth/csrf")
        h = {"Accept": "application/json"}
        if body is not None:
            h["Content-Type"] = "application/json"
        if method != "GET":
            h["X-XSRF-TOKEN"] = self.cookies.get("XSRF-TOKEN", "")
        if self.cookies:
            h["Cookie"] = "; ".join(f"{k}={v}" for k, v in self.cookies.items())
        h.update(headers or {})
        data = json.dumps(body).encode() if body is not None else None
        req = urllib.request.Request(WEB + path, data=data, method=method, headers=h)
        try:
            res = urllib.request.urlopen(req, timeout=60)
            status, raw, hdrs = res.status, res.read(), res.headers
        except urllib.error.HTTPError as e:
            status, raw, hdrs = e.code, e.read(), e.headers
        for c in hdrs.get_all("Set-Cookie") or []:
            name, value = c.split(";", 1)[0].split("=", 1)
            if "Max-Age=0" in c:
                self.cookies.pop(name, None)
            else:
                self.cookies[name] = value
        payload = json.loads(raw) if raw else None
        if status not in ok:
            raise RuntimeError(f"{method} {path} -> HTTP {status}: {payload}")
        return status, payload


def mail_token(to, subject_part):
    for _ in range(40):
        q = urllib.parse.quote(f"to:{to}")
        found = json.load(urllib.request.urlopen(f"{MAILPIT}/api/v1/search?query={q}", timeout=10))
        for m in found.get("messages", []):
            if subject_part in m["Subject"]:
                msg = json.load(urllib.request.urlopen(f"{MAILPIT}/api/v1/message/{m['ID']}", timeout=10))
                hit = re.search(r"token=([A-Za-z0-9_-]{43})", msg["Text"])
                if hit:
                    return hit.group(1)
        time.sleep(0.5)
    raise RuntimeError(f"E-mail '{subject_part}' para {to} não chegou ao Mailpit")


def account(person):
    """Cadastra (se preciso), confirma o e-mail e faz login."""
    s = Session()
    status, _ = s.request("POST", "/api/v1/auth/login", {"email": person["email"], "password": PASSWORD}, ok=(200, 401, 403))
    if status == 200:
        print(f"  conta existente: {person['email']}")
        return s
    s.request("POST", "/api/v1/auth/register", {**person, "password": PASSWORD, "acceptTerms": True})
    s.request("POST", "/api/v1/auth/verify-email", {"token": mail_token(person["email"], "Confirme")})
    s.request("POST", "/api/v1/auth/login", {"email": person["email"], "password": PASSWORD})
    print(f"  conta criada: {person['email']}")
    return s


def week(start, end, days=range(1, 7)):
    return [{"dayOfWeek": d, "start": start, "end": end} for d in days]


def main():
    print("1. Contas")
    admin, pro, client = account(ADMIN), account(PRO), account(CLIENT)

    print("2. Negócio")
    _, me = admin.request("GET", "/api/v1/me")
    mine = [m for m in me["memberships"] if m["businessName"] == BUSINESS["name"]]
    if mine:
        biz_id, slug = mine[0]["businessId"], mine[0]["businessSlug"]
        print(f"  negócio existente: /n/{slug}")
    else:
        _, b = admin.request("POST", "/api/v1/businesses", BUSINESS)
        biz_id, slug = b["id"], b["slug"]
        base = f"/api/v1/businesses/{biz_id}"
        admin.request("PUT", f"{base}/working-hours", {"ranges": week("09:00", "19:00", range(1, 6)) + week("09:00", "15:00", [6])})
        services = [admin.request("POST", f"{base}/services", s)[1]["id"] for s in SERVICES]
        pros = []
        for p in PROFESSIONALS:
            pid = admin.request("POST", f"{base}/professionals", p)[1]["id"]
            admin.request("PUT", f"{base}/professionals/{pid}/working-hours",
                          {"ranges": week("09:00", "12:00", range(1, 6)) + week("13:00", "19:00", range(1, 6)) + week("09:00", "15:00", [6])})
            admin.request("PUT", f"{base}/professionals/{pid}/services", {"serviceIds": services})
            pros.append(pid)
        # Profissional entra por convite e fica vinculada ao perfil "Ana Ribeiro".
        admin.request("POST", f"{base}/invitations", {"email": PRO["email"], "role": "PROFESSIONAL", "professionalId": pros[0]})
        pro.request("POST", "/api/v1/invitations/accept", {"token": mail_token(PRO["email"], "Convite")})
        print(f"  negócio criado: /n/{slug} ({len(services)} serviços, {len(pros)} profissionais)")

    print("3. Agendamentos futuros do cliente")
    _, upcoming = client.request("GET", "/api/v1/me/appointments?scope=upcoming&page=0&size=20")
    if upcoming["totalItems"] == 0:
        _, catalog = client.request("GET", f"/api/v1/public/businesses/{slug}")
        service_by_name = {s["name"]: s["id"] for s in catalog["services"]}
        booked, day = 0, date.today() + timedelta(days=1)
        wanted = ["Corte e barba", "Corte masculino"]
        while booked < len(wanted) and day < date.today() + timedelta(days=21):
            if day.weekday() < 5:
                sid = service_by_name[wanted[booked]]
                _, av = client.request("GET", f"/api/v1/public/businesses/{slug}/availability?serviceId={sid}&date={day}")
                afternoon = [x for x in av.get("slots", []) if "T15:" in x["startsAt"] or "T16:" in x["startsAt"]]
                if afternoon:
                    client.request("POST", "/api/v1/appointments",
                                   {"businessId": biz_id, "serviceId": sid, "startsAt": afternoon[0]["startsAt"],
                                    "notes": "Prefiro máquina 2 nas laterais."},
                                   headers={"Idempotency-Key": "demo-" + uuid.uuid4().hex[:16]})
                    booked += 1
                    day += timedelta(days=2)
                    continue
            day += timedelta(days=1)
        print(f"  {booked} agendamentos criados")
    else:
        print(f"  {upcoming['totalItems']} agendamentos já existentes")

    print("4. Histórico de 30 dias para o painel")
    root = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    with open(os.path.join(root, "infra", "dev", "demo-data.sql"), "rb") as sql:
        subprocess.run(["docker", "compose", "exec", "-T", "postgres", "psql", "-q", "-U",
                        os.environ.get("POSTGRES_SUPERUSER", "postgres"), "-d", os.environ.get("DB_NAME", "agendai"),
                        "-v", f"slug={slug}", "-v", f"customer={CLIENT['email']}", "-f", "-"],
                       stdin=sql, cwd=root, check=True)

    print("\nPronto. Acesse", WEB, "com:")
    for role, p in (("Administradora", ADMIN), ("Profissional", PRO), ("Cliente", CLIENT)):
        print(f"  {role:15} {p['email']:28} senha: {PASSWORD}")
    print(f"  Página pública: {WEB}/n/{slug}")


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:  # noqa: BLE001
        print("Erro:", exc, file=sys.stderr)
        sys.exit(1)
