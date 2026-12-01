#!/usr/bin/env python3
"""Minimal SMTP capture server for QA: accepts mail on 1025 and appends it to /tmp/lms-mail.log."""
import socketserver
import sys

LOG = "/tmp/lms-mail.log"


class Handler(socketserver.StreamRequestHandler):
    def send(self, line):
        self.wfile.write((line + "\r\n").encode())
        self.wfile.flush()

    def handle(self):
        self.send("220 localhost fake-smtp")
        data_mode = False
        buf = []
        while True:
            raw = self.rfile.readline()
            if not raw:
                return
            line = raw.decode("utf-8", "replace").rstrip("\r\n")
            if data_mode:
                if line == ".":
                    data_mode = False
                    with open(LOG, "a", encoding="utf-8") as f:
                        f.write("\n===== MESSAGE =====\n" + "\n".join(buf) + "\n===== END =====\n")
                    buf = []
                    self.send("250 2.0.0 queued")
                else:
                    buf.append(line[1:] if line.startswith("..") else line)
                continue
            upper = line.upper()
            if upper.startswith("EHLO") or upper.startswith("HELO"):
                self.send("250-localhost")
                self.send("250 8BITMIME")
            elif upper.startswith("MAIL FROM"):
                self.send("250 2.1.0 ok")
            elif upper.startswith("RCPT TO"):
                self.send("250 2.1.5 ok")
            elif upper == "DATA":
                self.send("354 end with .")
                data_mode = True
            elif upper == "QUIT":
                self.send("221 bye")
                return
            elif upper == "RSET":
                self.send("250 ok")
            else:
                self.send("250 ok")


class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 1025
    open(LOG, "w").close()
    with Server(("127.0.0.1", port), Handler) as server:
        print(f"fake smtp on {port}, logging to {LOG}", flush=True)
        server.serve_forever()
