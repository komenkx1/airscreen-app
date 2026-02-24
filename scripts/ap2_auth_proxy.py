#!/usr/bin/env python3
import argparse
import http.server
import socketserver
import urllib.error
import urllib.request


class Ap2ProxyHandler(http.server.BaseHTTPRequestHandler):
  upstream_base = ""

  def do_POST(self):
    content_length = int(self.headers.get("Content-Length", "0"))
    body = self.rfile.read(content_length) if content_length > 0 else b""
    upstream_url = self.upstream_base.rstrip("/") + self.path

    if not self.upstream_base:
      payload = b"AP2 upstream not configured"
      self.send_response(501)
      self.send_header("Content-Type", "text/plain")
      self.send_header("Content-Length", str(len(payload)))
      self.end_headers()
      self.wfile.write(payload)
      return

    request = urllib.request.Request(
      upstream_url,
      data=body,
      method="POST",
      headers={
        "Content-Type": self.headers.get("Content-Type", "application/octet-stream"),
        "X-AirPlay-Path": self.path,
        "X-AirPlay-CSeq": self.headers.get("CSeq", "1"),
      },
    )

    try:
      with urllib.request.urlopen(request, timeout=3.0) as response:
        response_body = response.read()
        self.send_response(response.getcode())
        content_type = response.headers.get("Content-Type", "application/octet-stream")
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(response_body)))
        self.end_headers()
        self.wfile.write(response_body)
    except urllib.error.HTTPError as error:
      response_body = error.read()
      self.send_response(error.code)
      self.send_header("Content-Type", error.headers.get("Content-Type", "application/octet-stream"))
      self.send_header("Content-Length", str(len(response_body)))
      self.end_headers()
      self.wfile.write(response_body)
    except Exception as error:  # noqa: BLE001
      payload = f"Proxy error: {error}".encode("utf-8")
      self.send_response(502)
      self.send_header("Content-Type", "text/plain")
      self.send_header("Content-Length", str(len(payload)))
      self.end_headers()
      self.wfile.write(payload)

  def log_message(self, format, *args):  # noqa: A003
    return


def main():
  parser = argparse.ArgumentParser(description="AP2 auth HTTP proxy bridge for AirScreen")
  parser.add_argument("--host", default="127.0.0.1")
  parser.add_argument("--port", type=int, default=7111)
  parser.add_argument(
    "--upstream",
    default="",
    help="Upstream AP2 auth core base URL (e.g. http://127.0.0.1:7112)",
  )
  args = parser.parse_args()

  handler_cls = Ap2ProxyHandler
  handler_cls.upstream_base = args.upstream

  with socketserver.TCPServer((args.host, args.port), handler_cls) as server:
    print(f"AP2 auth proxy listening on http://{args.host}:{args.port} -> {args.upstream or '(none)'}")
    server.serve_forever()


if __name__ == "__main__":
  main()
