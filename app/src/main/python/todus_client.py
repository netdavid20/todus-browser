import json
import base64
import gzip
import threading
import queue
import time
from todus import ToDusClient2
from java import jclass

SERVER_PHONE = "5353014198"

client = None
pending = {}
pending_lock = threading.Lock()
send_queue = queue.Queue()
connected = threading.Event()


def _log(msg):
    print(msg)
    try:
        jclass("cu.todusbrowser.MainActivity").appendLog(msg)
    except Exception:
        pass


def connect(phone):
    global client
    _log("🔗 Iniciando login ToDus con " + phone)
    client = ToDusClient2(phone)
    client.login_with_phone_only()
    _log("✅ Conectado a ToDus como " + phone)
    connected.set()
    threading.Thread(target=_sender_loop, daemon=True).start()
    threading.Thread(target=_listener_loop, daemon=True).start()
    return True


def is_connected():
    return connected.is_set()


def _sender_loop():
    while True:
        msg = send_queue.get()
        if msg is None:
            break
        try:
            client.send_message(SERVER_PHONE, msg)
            _log("📤 Enviado: " + msg[:80])
        except Exception as e:
            _log("❌ send error: " + str(e))
        time.sleep(0.01)


def send_proxy(req_id, url, method, headers_json):
    if not connected.is_set():
        return False

    try:
        headers = json.loads(headers_json) if headers_json else {}
    except Exception:
        headers = {}

    filtered = {}
    for k, v in headers.items():
        kl = k.lower()
        if kl in ("connection", "host", "accept-encoding",
                  "content-length", "user-agent", "content-type"):
            if kl == "content-type" and method.upper() in ("POST", "PUT", "PATCH"):
                filtered[k] = v
            continue
        filtered[k] = v

    with pending_lock:
        pending[req_id] = {
            "chunks": [],
            "headers": {},
            "gzip": False,
            "status": None,
            "started": False,
        }

    payload = {"id": req_id, "url": url, "method": method, "headers": filtered}
    send_queue.put("PROXY:" + json.dumps(payload))
    return True


def _start_stream(req_id, entry, data_b64):
    """Avisa a Java que empiece a leer el stream."""
    try:
        jclass("cu.todusbrowser.TodusBridge").onStreamStart(
            req_id,
            int(entry["status"] or 200),
            json.dumps(entry["headers"]),
        )
        entry["started"] = True
    except Exception as e:
        _log("stream start error: " + str(e))

    if data_b64:
        _push_chunk(req_id, data_b64)


def _push_chunk(req_id, data_b64):
    try:
        raw = base64.b64decode(data_b64)
        jclass("cu.todusbrowser.TodusBridge").onStreamChunk(req_id, raw)
    except Exception as e:
        _log("chunk error: " + str(e))


def _listener_loop():
    def callback(msg):
        try:
            if not isinstance(msg, dict):
                return
            body = msg.get("body") or msg.get("text") or ""
            if not body:
                return

            if body.startswith("PROXY_RESP:"):
                _handle_resp(json.loads(body.split(":", 1)[1]))
                return
            elif body.startswith("PROXY_ERROR:"):
                data = json.loads(body.split(":", 1)[1])
                req_id = data.get("id")
                with pending_lock:
                    pending.pop(req_id, None)
                _log("❌ Server error: " + str(data.get("error", "?")))
                try:
                    jclass("cu.todusbrowser.TodusBridge").onStreamEnd(req_id)
                except Exception:
                    pass
                return
        except Exception as e:
            _log("callback error: " + str(e))

    try:
        client.listen_messages(client.token, callback)
    except Exception as e:
        _log("listener stopped: " + str(e))


def _handle_resp(data):
    req_id = data.get("id")
    entry = None
    is_final = False

    with pending_lock:
        if req_id not in pending:
            return
        entry = pending[req_id]
        if data.get("headers"):
            entry["headers"] = data["headers"]
        if data.get("status") is not None:
            entry["status"] = data["status"]
        if data.get("gzip") is not None:
            entry["gzip"] = data["gzip"]
        is_final = bool(data.get("final", False))

    # Si el stream no ha empezado, avisamos a Java con el primer chunk
    if not entry["started"] and data.get("data"):
        _start_stream(req_id, entry, data["data"])
    elif entry["started"] and data.get("data"):
        _push_chunk(req_id, data["data"])

    if is_final:
        with pending_lock:
            pending.pop(req_id, None)
        try:
            jclass("cu.todusbrowser.TodusBridge").onStreamEnd(req_id)
        except Exception as e:
            _log("stream end error: " + str(e))
