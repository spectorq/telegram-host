import ast
import ctypes
import importlib
import importlib.metadata
import io
import json
import os
import re
import runpy
import shlex
import shutil
import ssl
import sys
import textwrap
import threading
import time
import traceback
import urllib.request
import zipfile

try:
    import certifi
    os.environ.setdefault("SSL_CERT_FILE", certifi.where())
    os.environ.setdefault("REQUESTS_CA_BUNDLE", certifi.where())
except Exception:
    certifi = None


class _CallbackStream(io.TextIOBase):
    def __init__(self, level: str, callback):
        super().__init__()
        self._level = level
        self._callback = callback
        self._buffer = ""
        self._lock = threading.Lock()

    def writable(self):
        return True

    def write(self, s):
        if not isinstance(s, str):
            s = str(s)
        with self._lock:
            self._buffer += s
            while "\n" in self._buffer:
                line, self._buffer = self._buffer.split("\n", 1)
                self._emit(line)
        return len(s)

    def flush(self):
        with self._lock:
            if self._buffer:
                self._emit(self._buffer)
                self._buffer = ""

    def _emit(self, line: str):
        try:
            lvl = self._level
            upper = line.upper()
            if "TRACEBACK" in upper or "ERROR" in upper or "EXCEPTION" in upper or "CRITICAL" in upper:
                lvl = "ERR"
            elif "WARN" in upper:
                lvl = "WARN"
            self._callback.onLogLine(lvl, line)
        except Exception:
            pass


_bot_lock = threading.Lock()
_bot_thread = None
_bot_running = False
_stop_requested = False


def ensure_site_packages(site_packages_dir: str):
    if site_packages_dir:
        os.makedirs(site_packages_dir, exist_ok=True)
        if site_packages_dir not in sys.path:
            sys.path.insert(0, site_packages_dir)
    importlib.invalidate_caches()


def is_bot_running() -> bool:
    global _bot_running, _bot_thread
    return bool(_bot_running and _bot_thread is not None and _bot_thread.is_alive())


def run_bot_blocking(
    project_dir: str,
    entry_file: str,
    arguments: str,
    env_json: str,
    site_packages_dir: str,
    callback,
) -> int:
    """Runs the selected Python entry script directly inside project_dir (no file copying)."""
    global _bot_thread, _bot_running, _stop_requested

    with _bot_lock:
        if _bot_running:
            callback.onLogLine("ERR", "Бот уже запущен в текущем процессе.")
            return 2
        _bot_running = True
        _stop_requested = False
        _bot_thread = threading.current_thread()

    ensure_site_packages(site_packages_dir)
    abs_dir = os.path.abspath(project_dir)
    if not os.path.isdir(abs_dir):
        callback.onLogLine("ERR", f"Папка проекта не найдена: {abs_dir}")
        with _bot_lock:
            _bot_running = False
            _bot_thread = None
        return 3

    entry_clean = (entry_file or "").strip()
    if not entry_clean:
        callback.onLogLine("ERR", "Не указан главный Python-файл.")
        with _bot_lock:
            _bot_running = False
            _bot_thread = None
        return 3

    target_path = entry_clean if os.path.isabs(entry_clean) else os.path.abspath(os.path.join(abs_dir, entry_clean))
    if not os.path.isfile(target_path):
        callback.onLogLine("ERR", f"Главный файл не найден: {target_path}")
        with _bot_lock:
            _bot_running = False
            _bot_thread = None
        return 4

    old_cwd = os.getcwd()
    old_argv = list(sys.argv)
    old_stdout = sys.stdout
    old_stderr = sys.stderr
    old_env = dict(os.environ)
    path_inserted = False
    if abs_dir not in sys.path:
        sys.path.insert(0, abs_dir)
        path_inserted = True

    out_stream = _CallbackStream("INFO", callback)
    err_stream = _CallbackStream("ERR", callback)
    exit_code = 0

    try:
        # Load optional .env in project_dir first, then explicit profile env vars
        dotenv_path = os.path.join(abs_dir, ".env")
        if os.path.isfile(dotenv_path):
            try:
                with open(dotenv_path, "r", encoding="utf-8") as df:
                    for raw_line in df:
                        stripped = raw_line.strip()
                        if not stripped or stripped.startswith("#") or "=" not in stripped:
                            continue
                        k, v = stripped.split("=", 1)
                        k = k.strip()
                        v = v.strip().strip('"').strip("'")
                        if k:
                            os.environ[k] = v
            except Exception as exc:
                out_stream.write(f"[TeleM] Предупреждение чтения .env: {exc}\n")

        if env_json:
            try:
                env_map = json.loads(env_json)
                if isinstance(env_map, dict):
                    for k, v in env_map.items():
                        if k:
                            os.environ[str(k)] = "" if v is None else str(v)
            except Exception as exc:
                out_stream.write(f"[TeleM] Ошибка разбора env: {exc}\n")

        os.chdir(abs_dir)
        args_list = shlex.split(arguments) if arguments and arguments.strip() else []
        sys.argv = [target_path] + args_list
        sys.stdout = out_stream
        sys.stderr = err_stream

        callback.onLogLine("INFO", f"[TeleM] cwd={abs_dir} | entry={os.path.relpath(target_path, abs_dir)}")
        runpy.run_path(target_path, run_name="__main__")
    except KeyboardInterrupt:
        out_stream.flush()
        err_stream.flush()
        callback.onLogLine("INFO", "[TeleM] Получен сигнал мягкой остановки (KeyboardInterrupt).")
        exit_code = 0 if _stop_requested else 130
    except SystemExit as exc:
        out_stream.flush()
        err_stream.flush()
        code = exc.code
        if code is None:
            exit_code = 0
        elif isinstance(code, int):
            exit_code = code
        else:
            callback.onLogLine("ERR", str(code))
            exit_code = 1
    except Exception:
        out_stream.flush()
        err_stream.flush()
        tb = traceback.format_exc()
        for line in tb.splitlines():
            callback.onLogLine("ERR", line)
        if "ImportError" in tb or "ModuleNotFoundError" in tb:
            callback.onLogLine(
                "WARN",
                "💡 Во встроенном Python предустановлен aiogram 2.x; если скрипту нужен aiogram 3.x (BaseMiddleware, DefaultBotProperties) или нативный C/Rust-модуль (pydantic-core, msgspec, uvloop, onnxruntime, curl_cffi), переключите проект на движок «Termux»!"
            )
        exit_code = 1
    finally:
        try:
            out_stream.flush()
            err_stream.flush()
        except Exception:
            pass
        sys.stdout = old_stdout
        sys.stderr = old_stderr
        sys.argv = old_argv
        os.environ.clear()
        os.environ.update(old_env)
        try:
            os.chdir(old_cwd)
        except Exception:
            pass
        if path_inserted:
            try:
                sys.path.remove(abs_dir)
            except ValueError:
                pass
        with _bot_lock:
            _bot_running = False
            _bot_thread = None

    return exit_code


def request_graceful_stop() -> bool:
    """Injects KeyboardInterrupt into running bot thread so try/finally and SQLite WAL close cleanly."""
    global _stop_requested, _bot_thread, _bot_running
    with _bot_lock:
        _stop_requested = True
        thread = _bot_thread
        running = _bot_running
    if not running or thread is None or not thread.is_alive():
        return False
    tid = thread.ident
    if tid is None:
        return False
    res = ctypes.pythonapi.PyThreadState_SetAsyncExc(
        ctypes.c_ulong(tid),
        ctypes.py_object(KeyboardInterrupt),
    )
    if res > 1:
        ctypes.pythonapi.PyThreadState_SetAsyncExc(ctypes.c_ulong(tid), None)
        return False
    return res == 1


def execute_python_snippet(
    code_text: str,
    cwd: str,
    site_packages_dir: str,
) -> str:
    """Executes Python heredoc or -c snippet inside cwd and returns captured stdout + stderr."""
    ensure_site_packages(site_packages_dir)
    abs_dir = os.path.abspath(cwd) if cwd and os.path.isdir(cwd) else os.getcwd()
    if abs_dir not in sys.path:
        sys.path.insert(0, abs_dir)

    buf = io.StringIO()
    old_cwd = os.getcwd()
    old_stdout = sys.stdout
    old_stderr = sys.stderr
    try:
        os.chdir(abs_dir)
        sys.stdout = buf
        sys.stderr = buf
        ns = {"__name__": "__main__", "__file__": os.path.join(abs_dir, "<terminal>")}
        compiled = compile(code_text, "<terminal>", "exec")
        exec(compiled, ns, ns)
    except SystemExit as exc:
        if exc.code not in (None, 0):
            buf.write(f"\nSystemExit: {exc.code}\n")
    except Exception:
        buf.write("\n" + traceback.format_exc())
    finally:
        sys.stdout = old_stdout
        sys.stderr = old_stderr
        try:
            os.chdir(old_cwd)
        except Exception:
            pass
    return buf.getvalue()


def execute_python_module(
    module_name: str,
    module_args_json: str,
    cwd: str,
    site_packages_dir: str,
) -> str:
    """Executes `python -m <module> [args...]` inside cwd and returns captured stdout + stderr."""
    ensure_site_packages(site_packages_dir)
    abs_dir = os.path.abspath(cwd) if cwd and os.path.isdir(cwd) else os.getcwd()
    if abs_dir not in sys.path:
        sys.path.insert(0, abs_dir)

    try:
        args_list = json.loads(module_args_json) if module_args_json else []
        if not isinstance(args_list, list):
            args_list = []
    except Exception:
        args_list = []

    buf = io.StringIO()
    old_cwd = os.getcwd()
    old_argv = list(sys.argv)
    old_stdout = sys.stdout
    old_stderr = sys.stderr
    try:
        os.chdir(abs_dir)
        sys.argv = [module_name] + [str(a) for a in args_list]
        sys.stdout = buf
        sys.stderr = buf
        runpy.run_module(module_name, run_name="__main__", alter_sys=True)
    except SystemExit as exc:
        if exc.code not in (None, 0):
            buf.write(f"\nSystemExit: {exc.code}\n")
    except Exception:
        buf.write("\n" + traceback.format_exc())
    finally:
        sys.argv = old_argv
        sys.stdout = old_stdout
        sys.stderr = old_stderr
        try:
            os.chdir(old_cwd)
        except Exception:
            pass
    return buf.getvalue()


def list_installed_packages(site_packages_dir: str) -> str:
    ensure_site_packages(site_packages_dir)
    items = []
    seen = set()
    for dist in importlib.metadata.distributions():
        name = dist.metadata.get("Name") or ""
        ver = dist.version or ""
        key = name.lower()
        if name and key not in seen:
            seen.add(key)
            items.append((name, ver))
    items.sort(key=lambda x: x[0].lower())
    return json.dumps([{"name": n, "version": v} for n, v in items], ensure_ascii=False)


def _ssl_context():
    if certifi is not None:
        return ssl.create_default_context(cafile=certifi.where())
    return ssl.create_default_context()


def _parse_req_name(req_str: str):
    cleaned = req_str.split(";")[0].strip()
    m = re.match(r"^([A-Za-z0-9._-]+)", cleaned)
    return m.group(1) if m else None


def _should_install_dep(req_str: str) -> bool:
    if ";" not in req_str:
        return True
    marker = req_str.split(";", 1)[1].strip()
    if "extra ==" in marker or "extra==" in marker:
        return False
    try:
        from packaging.markers import Marker
        return Marker(marker).evaluate()
    except Exception:
        return True


def _extract_wheel(whl_path: str, site_packages_dir: str):
    real_root = os.path.realpath(site_packages_dir)
    with zipfile.ZipFile(whl_path, "r") as zf:
        for member in zf.infolist():
            dest = os.path.realpath(os.path.join(real_root, member.filename))
            if dest != real_root and not dest.startswith(real_root + os.sep):
                raise ValueError(f"Unsafe wheel path: {member.filename}")
        zf.extractall(site_packages_dir)


def _select_pure_wheel_from_pypi(data: dict, spec_str: str):
    urls = data.get("urls", [])
    info = data.get("info", {})
    latest_ver = info.get("version", "")

    def find_pure(url_list):
        for u in url_list or []:
            fn = u.get("filename", "")
            if fn.endswith("-none-any.whl"):
                return u
        return None

    try:
        from packaging.requirements import Requirement
        from packaging.version import Version
        req = Requirement(spec_str)
        specifier = req.specifier
    except Exception:
        specifier = None

    if specifier is None or len(specifier) == 0:
        return latest_ver, find_pure(urls), info.get("requires_dist") or []

    # Check if latest already matches
    try:
        from packaging.version import Version
        if latest_ver and Version(latest_ver) in specifier:
            pure = find_pure(urls)
            if pure is not None:
                return latest_ver, pure, info.get("requires_dist") or []
    except Exception:
        pass

    # Search releases in descending version order for a matching *-none-any.whl
    releases = data.get("releases") or {}
    candidates = []
    try:
        from packaging.version import Version
        for ver_str, files in releases.items():
            try:
                v = Version(ver_str)
            except Exception:
                continue
            if v in specifier:
                pure = find_pure(files)
                if pure is not None:
                    candidates.append((v, ver_str, pure))
        candidates.sort(key=lambda x: x[0], reverse=True)
    except Exception:
        candidates = []

    if candidates:
        _, best_ver, best_wheel = candidates[0]
        return best_ver, best_wheel, info.get("requires_dist") or []
    return latest_ver, None, info.get("requires_dist") or []


def install_pure_python_package(
    package_spec: str,
    site_packages_dir: str,
    upgrade: bool = False,
) -> str:
    """
    Runtime pure-Python wheel installer via PyPI JSON API or local .whl file.
    Downloads/extracts *-none-any.whl into site_packages_dir with PEP 440 version resolution.
    """
    ensure_site_packages(site_packages_dir)
    spec = (package_spec or "").strip()
    if not spec:
        return "Укажите имя пакета, например: pip install pyTelegramBotAPI"

    # Support local .whl path
    if spec.lower().endswith(".whl") and os.path.isfile(spec):
        whl_name = os.path.basename(spec)
        try:
            _extract_wheel(spec, site_packages_dir)
            importlib.invalidate_caches()
            return f"✓ Установлен локальный wheel: {whl_name}"
        except Exception as exc:
            return f"✗ Ошибка установки локального wheel {whl_name}: {exc}"

    logs = []
    visited = set()
    queue = [spec]
    ctx = _ssl_context()

    installed_map = {}
    for d in importlib.metadata.distributions():
        nm = d.metadata.get("Name")
        if nm:
            norm_nm = re.sub(r"[-_.]+", "-", nm).lower()
            installed_map[norm_nm] = d.version

    while queue:
        current = queue.pop(0).split(";")[0].strip()
        pkg_name = _parse_req_name(current)
        if not pkg_name:
            continue
        norm = re.sub(r"[-_.]+", "-", pkg_name).lower()
        if norm in visited:
            continue
        visited.add(norm)

        if not upgrade and norm in installed_map:
            inst_ver = installed_map[norm]
            satisfied = False
            try:
                from packaging.requirements import Requirement
                from packaging.version import Version
                req_obj = Requirement(current)
                satisfied = len(req_obj.specifier) == 0 or (Version(inst_ver) in req_obj.specifier)
            except Exception:
                satisfied = (current == pkg_name)
            if satisfied:
                logs.append(f"• {pkg_name} ({inst_ver}) уже установлен.")
                continue

        url = f"https://pypi.org/pypi/{pkg_name}/json"
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "TeleM-Host/2.0"})
            with urllib.request.urlopen(req, timeout=20, context=ctx) as resp:
                data = json.loads(resp.read().decode("utf-8"))
        except Exception as exc:
            logs.append(f"✗ Не удалось получить {pkg_name} с PyPI: {exc}")
            continue

        version, pure_wheel, req_dists = _select_pure_wheel_from_pypi(data, current)

        if pure_wheel is None:
            logs.append(
                f"⚠ Пакет {current} ({version}) не имеет pure-Python wheel (*-none-any.whl) или содержит бинарный код (C/Rust). "
                f"Используйте встроенный пакет, pure-Python версию (например pydantic<2) или режим Termux Bridge."
            )
            continue

        whl_url = pure_wheel["url"]
        whl_name = pure_wheel["filename"]
        logs.append(f"↓ Скачиваю {whl_name}…")
        tmp_path = os.path.join(site_packages_dir, f".tmp_{whl_name}")
        try:
            req_w = urllib.request.Request(whl_url, headers={"User-Agent": "TeleM-Host/2.0"})
            with urllib.request.urlopen(req_w, timeout=45, context=ctx) as wresp, open(tmp_path, "wb") as wf:
                shutil.copyfileobj(wresp, wf)
            _extract_wheel(tmp_path, site_packages_dir)
            installed_map[norm] = version
            logs.append(f"✓ Установлен {pkg_name}=={version}")
        except Exception as exc:
            logs.append(f"✗ Ошибка распаковки {whl_name}: {exc}")
        finally:
            if os.path.exists(tmp_path):
                try:
                    os.remove(tmp_path)
                except Exception:
                    pass

        for dep in req_dists:
            if _should_install_dep(dep):
                dep_clean = dep.split(";")[0].strip()
                if dep_clean:
                    queue.append(dep_clean)

    importlib.invalidate_caches()
    return "\n".join(logs)


def uninstall_package(pkg_name: str, site_packages_dir: str) -> str:
    ensure_site_packages(site_packages_dir)
    target = re.sub(r"[-_.]+", "-", (pkg_name or "").strip()).lower()
    if not target:
        return "Укажите имя пакета для удаления."
    removed = []
    if os.path.isdir(site_packages_dir):
        for entry in os.listdir(site_packages_dir):
            norm_entry = re.sub(r"[-_.]+", "-", entry).lower()
            if norm_entry == target or norm_entry.startswith(target + "-"):
                full = os.path.join(site_packages_dir, entry)
                if os.path.isdir(full):
                    shutil.rmtree(full, ignore_errors=True)
                else:
                    try:
                        os.remove(full)
                    except Exception:
                        pass
                removed.append(entry)
    importlib.invalidate_caches()
    if removed:
        return f"✓ Удалено из user site-packages: {', '.join(removed)}"
    return f"Пакет {pkg_name} не найден в пользовательских пакетах (возможно он встроен в APK)."


def _decode_unicode_escapes(text: str):
    invisible = {"0000", "200b", "200c", "200d", "2060", "feff", "fffe"}
    found = re.findall(r"\\u[0-9a-fA-F]{4}|\\U[0-9a-fA-F]{8}|\\x[0-9a-fA-F]{2}", text)
    visible = [f for f in found if f[2:].lower() not in invisible]
    if not visible:
        return text, False

    def dec4(m):
        c = m.group(1).lower()
        return m.group(0) if c in invisible else chr(int(c, 16))

    fixed = re.sub(r"\\u([0-9a-fA-F]{4})", dec4, text)
    fixed = re.sub(r"\\U([0-9a-fA-F]{8})", lambda m: chr(int(m.group(1), 16)), fixed)
    fixed = re.sub(r"\\x([0-9a-fA-F]{2})", lambda m: chr(int(m.group(1), 16)), fixed)
    return fixed, True


def validate_python_code(code: str) -> str:
    try:
        ast.parse(code)
        compile(code, "<validate>", "exec")
        return json.dumps({"ok": True, "error": ""}, ensure_ascii=False)
    except SyntaxError as exc:
        return json.dumps({"ok": False, "error": f"Line {exc.lineno}: {exc.msg}"}, ensure_ascii=False)
    except Exception as exc:
        return json.dumps({"ok": False, "error": str(exc)}, ensure_ascii=False)


def preview_ast_patch(
    file_path: str,
    operation: str,
    target_func: str,
    new_code: str,
) -> str:
    """
    Computes a syntax-checked AST patch WITHOUT touching disk.
    operation: 'replace_function' | 'insert_function_after' | 'append_function'
    Returns JSON: {ok, message, beforeSnippet, afterSnippet, fullPatchedText}
    """
    try:
        cleaned = textwrap.dedent(new_code or "").strip()
        cleaned, decoded = _decode_unicode_escapes(cleaned)
        if not cleaned:
            return json.dumps({"ok": False, "message": "Пустой код патча"}, ensure_ascii=False)

        try:
            compile(cleaned, "<patch>", "exec")
        except SyntaxError as exc:
            return json.dumps({"ok": False, "message": f"Ошибка синтаксиса в новом коде: {exc}"}, ensure_ascii=False)

        if not os.path.isfile(file_path):
            return json.dumps({"ok": False, "message": f"Файл не найден: {file_path}"}, ensure_ascii=False)

        with open(file_path, "r", encoding="utf-8") as f:
            source = f.read()

        lines = source.splitlines()
        before_snippet = ""
        after_snippet = cleaned

        if operation == "append_function":
            tail_lines = lines[-8:] if len(lines) > 8 else lines
            before_snippet = "\n".join(tail_lines)
            full_result = source.rstrip() + "\n\n\n" + cleaned + "\n"
        else:
            tree = ast.parse(source)
            start_line = None
            end_line = None
            for node in ast.walk(tree):
                if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef)) and node.name == target_func:
                    start_line = node.decorator_list[0].lineno if node.decorator_list else node.lineno
                    end_line = node.end_lineno
                    break
            if not start_line or not end_line:
                return json.dumps(
                    {"ok": False, "message": f"Функция {target_func}() не найдена в файле"},
                    ensure_ascii=False,
                )

            if operation == "replace_function":
                before_snippet = "\n".join(lines[start_line - 1 : end_line])
                full_result = "\n".join(lines[: start_line - 1]) + "\n" + cleaned + "\n" + "\n".join(lines[end_line:])
            elif operation == "insert_function_after":
                before_snippet = "\n".join(lines[max(0, end_line - 4) : end_line])
                full_result = "\n".join(lines[:end_line]) + "\n\n" + cleaned + "\n\n" + "\n".join(lines[end_line:])
            else:
                return json.dumps({"ok": False, "message": f"Неизвестная операция: {operation}"}, ensure_ascii=False)

        if not full_result.endswith("\n"):
            full_result += "\n"

        compile(full_result, file_path, "exec")
        ast.parse(full_result)
        note = "AST и синтаксис проверены ✅" + (" (unicode-escape декодирован)" if decoded else "")
        return json.dumps(
            {
                "ok": True,
                "message": note,
                "beforeSnippet": before_snippet,
                "afterSnippet": after_snippet,
                "fullPatchedText": full_result,
            },
            ensure_ascii=False,
        )
    except Exception as exc:
        return json.dumps({"ok": False, "message": f"Ошибка AST-патчера: {exc}"}, ensure_ascii=False)
