"""Serve docs/ for the landing checks: python3 serve.py <port> <dir>

A threaded server with a deep accept queue. The plain `python3 -m http.server`
drops connections when check-hero-overlap.mjs opens many browsers at once.
Local use only: binds to 127.0.0.1.
"""
import functools
import http.server
import sys


class Server(http.server.ThreadingHTTPServer):
    request_queue_size = 256


port, root = int(sys.argv[1]), sys.argv[2]
handler = functools.partial(http.server.SimpleHTTPRequestHandler, directory=root)
http.server.test(HandlerClass=handler, ServerClass=Server, port=port, bind="127.0.0.1")
