#!/usr/bin/env python3

import asyncio
import gc
import html
import logging
import os
import re
import resource
import time
import warnings

from aiogram import BaseMiddleware, Bot, Dispatcher, F, Router, types
from aiogram.client.default import DefaultBotProperties
from aiogram.client.session.aiohttp import AiohttpSession
from aiogram.enums import ChatType
from aiogram.filters import Command
from aiogram.fsm.context import FSMContext

warnings.filterwarnings("ignore", message="No parser was explicitly specified")
gc.set_threshold(50000, 10, 10)

try:
    import msgspec

    class _JsonEngine:
        loads = staticmethod(msgspec.json.decode)

        @staticmethod
        def dumps(obj, **kwargs):
            return msgspec.json.encode(obj).decode("utf-8")

    json_engine = _JsonEngine
except ImportError:
    try:
        import ujson

        class _JsonEngine:
            loads = staticmethod(ujson.loads)

            @staticmethod
            def dumps(obj, **kwargs):
                return ujson.dumps(obj, ensure_ascii=False)

        json_engine = _JsonEngine
    except ImportError:
        import json

        class _JsonEngine:
            loads = staticmethod(json.loads)

            @staticmethod
            def dumps(obj, **kwargs):
                return json.dumps(obj, ensure_ascii=False)

        json_engine = _JsonEngine

try:
    import uvloop
    _loop_factory = uvloop.new_event_loop
except ImportError:
    _loop_factory = None

import config
import fate
import model
import model_ai
import roles
import sili
import mother
import larisa
import personal
import plan
import settings
import help
import messages
import text
import ban
from ban import router as ban_router
import reputation
import extra
import dost
import translate
import rp
import weather
import reaction
import pkxd
import shipping
import nakrut
import mentions
import fonts
import file
import support
import host
import profile
import dates
from start_db import init_start_db

_RE_SPACES = re.compile(r"\s+")
_FATE_CARD_TRIGGERS = frozenset({"/card", ".карта", ". карта", "!карта", "! карта"})


def is_fate_card_trigger(text_val: str) -> bool:
    if not text_val:
        return False
    normalized = _RE_SPACES.sub(" ", text_val.strip().lower())
    return normalized in _FATE_CARD_TRIGGERS


logging.basicConfig(level=logging.ERROR, force=True)


class NetworkErrorThrottleFilter(logging.Filter):
    def __init__(self, interval=1800):
        super().__init__()
        self.interval = interval
        self.last_logged = 0

    def filter(self, record):
        msg = record.getMessage()
        if any(x in msg for x in ("TelegramNetworkError", "ClientConnectorError", "ServerDisconnectedError")):
            now = time.time()
            if now - self.last_logged < self.interval:
                return False
            self.last_logged = now
            return True
        return True


logging.getLogger("aiogram.dispatcher").addFilter(NetworkErrorThrottleFilter(interval=1800))

session = AiohttpSession(timeout=60, json_loads=json_engine.loads, json_dumps=json_engine.dumps)
bot = Bot(token=config.TELEGRAM_TOKEN, default=DefaultBotProperties(parse_mode="Markdown"), session=session)
dp = Dispatcher()

import anonymous
import link


@dp.error()
async def on_error(event: types.ErrorEvent):
    logging.getLogger(__name__).exception("update error: %s", event.exception)


@dp.message(Command("diag"))
async def cmd_diag(message: types.Message):
    if not message.from_user or message.from_user.id != mother.OWNER_ID:
        return
    wait_msg = await message.reply("⏳ Замеряю активность за 3 секунды...", parse_mode="HTML")
    r1 = resource.getrusage(resource.RUSAGE_SELF)
    t0 = time.monotonic()
    await asyncio.sleep(3.0)
    dt = time.monotonic() - t0
    r2 = resource.getrusage(resource.RUSAGE_SELF)
    cpu_ms = ((r2.ru_utime - r1.ru_utime) + (r2.ru_stime - r1.ru_stime)) * 1000.0
    cpu_pct = (cpu_ms / (dt * 1000.0)) * 100.0
    wakes = (r2.ru_nvcsw - r1.ru_nvcsw) + (r2.ru_nivcsw - r1.ru_nivcsw)
    rss_mb = r2.ru_maxrss / 1024.0
    try:
        fds = len(os.listdir("/proc/self/fd"))
    except Exception:
        fds = -1
    cur = asyncio.current_task()
    lines = []
    for t in sorted(asyncio.all_tasks(), key=lambda x: x.get_name()):
        if t is cur or t.done():
            continue
        coro = t.get_coro()
        cname = getattr(coro, "__qualname__", None) or getattr(coro, "__name__", str(coro))
        frame = getattr(coro, "cr_frame", None)
        loc = f"{os.path.basename(frame.f_code.co_filename)}:{frame.f_lineno}" if frame else "?"
        lines.append(f"• <code>{html.escape(cname)}</code> ({html.escape(loc)})")
    lite_keys = [k for k, v in mother._lite_tasks.items() if not v.done()]
    sub_keys = [k for k, v in mother._sub_procs.items() if v.returncode is None]
    tasks_txt = "\n".join(lines[:25]) or "нет"
    if len(lines) > 25:
        tasks_txt += f"\n<i>...и ещё {len(lines) - 25}</i>"
    lite_txt = ", ".join(lite_keys) if lite_keys else "нет"
    sub_txt = ", ".join(sub_keys) if sub_keys else "нет"
    report = (
        f"📊 <b>Диагностика за {dt:.1f}с</b>\n"
        f"CPU: <b>{cpu_ms:.1f} мс</b> ({cpu_pct:.2f}%) · Пробуждений: <b>{wakes}</b>\n"
        f"Пик RAM: <b>{rss_mb:.1f} МБ</b> · FD/сокетов: <b>{fds}</b>\n"
        f"Встроенные боты ({len(lite_keys)}): <code>{html.escape(lite_txt)}</code>\n"
        f"Процессы ({len(sub_keys)}): <code>{html.escape(sub_txt)}</code>\n\n"
        f"<b>Активные asyncio-задачи ({len(lines)}):</b>\n{tasks_txt}"
    )
    await wait_msg.edit_text(report, parse_mode="HTML")


link.register_link_start_handler(dp)
main_router = Router()

_flood_cache = {}


class GlobalProtectionMiddleware(BaseMiddleware):
    async def __call__(self, handler, event, data):
        u = getattr(event, "from_user", None)
        if u:
            if ban.is_banned(u.id):
                return None
            if u.id != mother.OWNER_ID:
                now = time.monotonic()
                u_times = _flood_cache.get(u.id)
                if u_times is not None:
                    while u_times and now - u_times[0] >= 1.5:
                        u_times.pop(0)
                    if len(u_times) >= 5:
                        return None
                    u_times.append(now)
                else:
                    if len(_flood_cache) > 3000:
                        stale = [uid for uid, ts in _flood_cache.items() if not ts or now - ts[-1] >= 1.5]
                        for uid in stale:
                            del _flood_cache[uid]
                        if len(_flood_cache) > 3000:
                            _flood_cache.clear()
                    _flood_cache[u.id] = [now]

        return await handler(event, data)


dp.message.middleware(GlobalProtectionMiddleware())
dp.callback_query.middleware(GlobalProtectionMiddleware())
dp.pre_checkout_query.middleware(GlobalProtectionMiddleware())

dp.include_router(link.router)
dp.include_router(ban_router)
dp.include_router(host.router)
dp.include_router(fate.router)
dp.include_router(profile.router)
dp.include_router(dates.router)
dp.include_router(anonymous.router)
dp.include_router(reputation.router)
dp.include_router(extra.router)
dp.include_router(dost.router)
dp.include_router(translate.router)
dp.include_router(weather.router)
dp.include_router(reaction.router)
dp.include_router(pkxd.router)
dp.include_router(shipping.router)
dp.include_router(rp.router)
dp.include_router(file.router)
dp.include_router(support.router)
dp.include_router(settings.router)
dp.include_router(help.router)
dp.include_router(mentions.router)
text.register_text_handlers(dp)
dp.include_router(larisa.router)
dp.include_router(sili.router)
dp.include_router(model_ai.router)
dp.include_router(plan.router)
dp.include_router(personal.router)
dp.include_router(mother.router)
dp.include_router(main_router)
messages.register_table_handlers(dp)
roles.register_roles_handlers(dp)


@main_router.message(F.chat.type == ChatType.PRIVATE)
async def private_ai(message: types.Message, state: FSMContext):
    u = message.from_user
    if not u or getattr(message, "successful_payment", None):
        return
    txt = message.text or ""
    if txt.startswith("/") or is_fate_card_trigger(txt):
        return
    if await state.get_state() is not None:
        return
    if not await settings.get_user_ai_enabled(u.id):
        return
    await sili.process_ai_answer(bot, message, is_group=False)


@main_router.message(F.chat.type.in_([ChatType.GROUP, ChatType.SUPERGROUP]))
async def group_ai(message: types.Message):
    u = message.from_user
    if not u or message.is_automatic_forward:
        return
    await mentions.track_user(message.chat.id, u.id, u.is_bot, u.username, u.first_name)
    txt = message.text or ""
    txt_low = txt.lower()
    if "@all" in txt_low:
        await mentions.process_all_command(message, bot)
        return
    if "@admin" in txt_low:
        await mentions.process_admins_command(message, bot)
        return
    if is_fate_card_trigger(txt):
        return
    if await translate.process_translation(message):
        return
    if txt.startswith((".", "!")):
        return
    await sili.process_ai_answer(bot, message, is_group=True)


async def on_startup(bot: Bot):
    try:
        import cards
    except Exception:
        pass
    roles.init_roles_db()

    async def _init_hist_and_settings():
        await sili.init_history_db()
        await settings.init_settings_db()

    async def _init_users_and_personal():
        await model_ai.init_users_db()
        await personal.init_personal_db()

    async def _init_extra_and_dost():
        await extra.init_extra_db()
        await dost.init_achievements_table()

    async def _init_plan_safe():
        try:
            await plan.init_plan_db()
            plan.scheduler.start(bot)
        except Exception:
            pass

    await asyncio.gather(
        link.init_db(),
        anonymous.init_db(),
        _init_users_and_personal(),
        _init_hist_and_settings(),
        larisa.init_larisa_db(),
        _init_plan_safe(),
        help.init_help_db(),
        rp.init_db(),
        translate.init_db(),
        support.init_support_db(),
        _init_extra_and_dost(),
        init_start_db(),
        mentions.init_db(),
        reaction.init_db(),
        fate.init_fate_db(),
    )
    pkxd.start_pkxd_monitor(bot)
    await mother.init_mother(bot)


async def on_shutdown(bot: Bot):
    try:
        plan.scheduler.shutdown()
    except Exception:
        pass
    await mother.shutdown_mother()


async def main():
    import ain
    dp.include_router(ain.router)
    await bot.delete_webhook(drop_pending_updates=True)
    dp.startup.register(on_startup)
    dp.shutdown.register(on_shutdown)
    allowed = [
        "message", "callback_query", "channel_post",
        "my_chat_member", "chat_member", "pre_checkout_query",
        "inline_query", "chosen_inline_result",
    ]
    await dp.emit_startup(bot=bot, **dp.workflow_data)
    try:
        await mother.synced_polling_loop(
            bot=bot,
            dp=dp,
            allowed_updates=allowed,
            grid_step=50,
            bot_key="__larisa__",
        )
    finally:
        await dp.emit_shutdown(bot=bot, **dp.workflow_data)
        try:
            await bot.session.close()
        except Exception:
            pass


if __name__ == "__main__":
    try:
        if _loop_factory is not None:
            asyncio.run(main(), loop_factory=_loop_factory)
        else:
            asyncio.run(main())
    except KeyboardInterrupt:
        pass
