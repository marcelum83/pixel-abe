#!/usr/bin/env python3
"""
Pixel ABE Local OTA Update Server & LAN Auto-Discovery Beacon

Serves `dist/version.json` and `dist/pixelabe-debug.apk` on port 8081 (never colliding
with OpenHub 2 on port 8080) and replies to UDP 8090 discovery probes from Pixel ABE.

Usage:
    python3 server/ota_server.py --port 8081
"""
import argparse
import json
import os
import socket
import threading
import time
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DIST_DIR = os.path.join(ROOT_DIR, "dist")
DISCOVERY_PORT = 8090
PROBE_MSG = b"PIXELABE_DISCOVER"


def get_lan_ip():
    try:
        ip = os.popen("ip route get 1.1.1.1 2>/dev/null | awk '{print $7}'").read().strip()
        if ip:
            return ip
    except Exception:
        pass
    return "127.0.0.1"


def start_udp_beacon(host_ip, port):
    def _loop():
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
        try:
            sock.bind(("", DISCOVERY_PORT))
        except Exception as exc:
            print(f"[PixelABE-OTA] UDP beacon bind warning: {exc}")
            return
        sock.settimeout(1.0)
        payload = json.dumps({
            "service": "pixelabe_ota",
            "server_host": f"{host_ip}:{port}",
            "ip": host_ip,
            "port": port,
        }).encode("utf-8")
        while True:
            try:
                data, addr = sock.recvfrom(512)
                if PROBE_MSG in data:
                    sock.sendto(payload, addr)
            except socket.timeout:
                continue
            except Exception:
                time.sleep(0.5)

    t = threading.Thread(target=_loop, daemon=True)
    t.start()
    return t


class OtaHandler(SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=DIST_DIR, **kwargs)

    def end_headers(self):
        self.send_header("Cache-Control", "no-store")
        super().end_headers()

    def do_GET(self):
        if self.path in ("/", "/index.html"):
            version_info = {}
            vpath = os.path.join(DIST_DIR, "version.json")
            if os.path.exists(vpath):
                try:
                    with open(vpath, "r", encoding="utf-8") as f:
                        version_info = json.load(f)
                except Exception:
                    pass
            apk = version_info.get("apk_filename", "pixelabe-debug.apk")
            ver = version_info.get("version", "dev")
            date_s = version_info.get("build_date", "")
            notes = version_info.get("changelog", "")
            html = (
                "<!doctype html><html><body style='background:#0c0e12;color:#f2f5fa;"
                "font-family:sans-serif;padding:24px'>"
                "<h2 style='color:#28c8ff'>Pixel ABE — OTA Update Server</h2>"
                f"<p>Latest build: <b>{ver}</b> ({date_s})</p>"
                f"<p style='color:#8c97ab'>{notes}</p>"
                f"<p><a style='display:inline-block;padding:12px 18px;background:#1ee3a8;"
                f"color:#0c0e12;font-weight:bold;border-radius:8px;text-decoration:none' "
                f"href='/{apk}'>Download {apk}</a></p>"
                "<p><a style='color:#28c8ff' href='/version.json'>version.json</a></p>"
                "</body></html>"
            ).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(html)))
            self.end_headers()
            self.wfile.write(html)
            return
        super().do_GET()


def main():
    parser = argparse.ArgumentParser(description="Pixel ABE Local OTA Update Server")
    parser.add_argument("--host", default=None, help="Advertised LAN IP")
    parser.add_argument("--port", type=int, default=8081, help="HTTP port (default 8081)")
    args = parser.parse_args()

    os.makedirs(DIST_DIR, exist_ok=True)
    lan_ip = args.host or get_lan_ip()
    start_udp_beacon(lan_ip, args.port)
    print("========================================================")
    print(f"Pixel ABE OTA Server LIVE at http://{lan_ip}:{args.port}")
    print(f"  version.json: http://{lan_ip}:{args.port}/version.json")
    print(f"  LAN Discovery Beacon: UDP {DISCOVERY_PORT}")
    print("========================================================")
    server = ThreadingHTTPServer(("0.0.0.0", args.port), OtaHandler)
    server.serve_forever()


if __name__ == "__main__":
    main()
