import asyncio
import os
import random
import re
import sys, json
from pathlib import Path
from telebot import asyncio_helper
from telebot.asyncio_helper import ApiTelegramException
from telebot.async_telebot import AsyncTeleBot
from telebot.types import (InputMediaDocument, InputRichBlockDetails, InputRichBlockDocument,
                           InputRichBlockParagraph, InputRichBlockPreformatted, InputRichBlockSectionHeading,
                           InputRichMessage, RichBlockCaption, RichTextBold, RichTextUrl)

BOT_TOKEN = os.environ.get("BOT_TOKEN")
CHAT_ID = os.environ.get("CHAT_ID")
MESSAGE_THREAD_ID = os.environ.get("MESSAGE_THREAD_ID")
DEVELOPING_THREAD_ID = os.environ.get("DEVELOPING_THREAD_ID")
RUN_URL = os.environ.get("RUN_URL")
TITLE = os.environ.get("TITLE")
VERSION = os.environ.get("VERSION")
BRANCH = os.environ.get("BRANCH")

API_ID = 21724
API_HASH = "3e0cb5efcd52300aec5994fdfc5bdc16"

BOT_API_BASE_URL = "http://127.0.0.1:8081"
NIGHTLY_LINK = "https://nightly.link/Baka-SU/BakaSU/workflows/build-manager/main/Manager-debug.zip"

asyncio_helper.API_URL = f"{BOT_API_BASE_URL}/bot{{0}}/{{1}}"
asyncio_helper.FILE_URL = f"{BOT_API_BASE_URL}/file/bot{{0}}/{{1}}"
asyncio_helper.REQUEST_TIMEOUT = 350

GITHUB_EVENT = json.loads(open(os.environ.get("GITHUB_EVENT_PATH"), "r").read())
GITHUB_REF_TYPE = os.environ.get("GITHUB_REF_TYPE")

commit_message = ''
commit_url = ''
commit_label = ''

def format_commit_messages(commits, max_length=600):
    formatted_commits = []
    commits_to_show = commits[::-1]

    for index, commit in enumerate(commits_to_show):
        message = commit['message'].strip()
        if len(message) > 200:
            message = message[:197] + '...'
        message += ' by ' + commit['author']['username']

        remaining = len(commits_to_show) - index - 1
        candidate_commits = formatted_commits + [message]
        candidate_message = '\n------\n'.join(candidate_commits)
        if remaining:
            candidate_message += f'\n(other {remaining} commits)'

        if len(candidate_message) > max_length:
            omitted_count = len(commits_to_show) - index
            omitted_message = f'(other {omitted_count} commits)'
            commit_message = '\n------\n'.join(formatted_commits)
            if commit_message:
                commit_message += '\n'
            return commit_message + omitted_message

        formatted_commits.append(message)

    return '\n------\n'.join(formatted_commits)

try:
    if 'commits' in GITHUB_EVENT:
        commits = GITHUB_EVENT['commits']
        commit_message = format_commit_messages(commits)
    elif 'head_commit' in GITHUB_EVENT:
        msg = GITHUB_EVENT["head_commit"]["message"]
        if len(msg) > 200:
            msg = msg[:197] + '...'
        commit_message = f'{msg.strip()}'
    else:
        commit_message = f'(no commit message)'
except IndexError:
    print("[!] IndexError Found! try another way to get commit...")
    try:
        if 'head_commit' in GITHUB_EVENT:
            msg = GITHUB_EVENT["head_commit"]["message"]
            if len(msg) > 200:
                msg = msg[:197] + '...'
            commit_message = f'{msg.strip()}'
    except:
        from traceback import print_exc
        print_exc()
        commit_message = f'(no commit message)'
except:
    from traceback import print_exc
    print_exc()
    commit_message = f'(Unexpected Error! So no commit message)'

if 'compare' in GITHUB_EVENT:
    commit_url = GITHUB_EVENT['compare']
    commit_label = 'Compare'
elif 'head_commit' in GITHUB_EVENT:
    commit_url = GITHUB_EVENT['head_commit']['url']
    commit_label = 'Commit'

MAIN_UPDATED_MSG = [
    "main branch updated, manager in there may outdated",
    "main 分支已更新，此 topic 的管理器可能已过时",
]

async def start_bot_api():
    print("[+] Starting Telegram Bot API")
    import subprocess
    global process
    process = subprocess.Popen(["./telegram-bot-api-binary", f"--api-id={API_ID}", f"--api-hash={API_HASH}", "--local"])
    

async def wait_for_bot_api():
    import aiohttp
    await start_bot_api()
    print("[+] Waiting for Telegram Bot API to start...")
    async with aiohttp.ClientSession() as session:
        for count in range(30):
            try:
                async with session.get(f"{BOT_API_BASE_URL}/bot{BOT_TOKEN}/getMe") as response:
                    if response.status < 500:
                        print("[+] Telegram Bot API started")
                        break
            except:
                print("Still wait..." + str(count))
                await asyncio.sleep(1)
                pass
        else:
            process.kill()
            print("[-] Failed to start Telegram Bot API")
            exit(1)
        return
        

def get_rich_message():
    blocks = [
        InputRichBlockSectionHeading(text=RichTextBold(TITLE), size=1),
        InputRichBlockParagraph(text=f"Branch: {BRANCH} · #ci_{VERSION}"),
        InputRichBlockPreformatted(text=commit_message),
    ]
    links = []
    if commit_url:
        links += [RichTextUrl(commit_label, commit_url), "   ·   "]
    links += [RichTextUrl("Workflow run", RUN_URL), "   ·   ", RichTextUrl("Latest Debug build", NIGHTLY_LINK)]
    blocks.append(InputRichBlockParagraph(text=links))
    if BRANCH != "main" and GITHUB_REF_TYPE != "tag":
        blocks.append(InputRichBlockParagraph(text=RichTextBold("⚠️⚠️DEV VERSION, PLEASE BACKUP BEFORE INSTALLATION⚠️⚠️")))
        blocks.append(InputRichBlockParagraph(text=RichTextBold("⚠️⚠️测试版，安装前请备份⚠️⚠️")))
    return InputRichMessage(blocks=blocks)

def get_main_updated_message():
    return InputRichMessage(blocks=[InputRichBlockParagraph(text=line) for line in MAIN_UPDATED_MSG],
                            skip_entity_detection=True)

ARCH_PATTERNS = {
    r'arm64|aarch64': 'arm64-v8a',
    r'armv7|armeabi': 'armeabi-v7a',
    r'x86_64|amd64': 'x86_64',
    r'x86|i686': 'x86',
    r'riscv64': 'riscv64',
}

def detect_arch_from_filename(apk_path):
    """Detect architecture from APK filename"""
    name = os.path.splitext(os.path.basename(apk_path))[0].lower()

    for pattern, arch in ARCH_PATTERNS.items():
        if re.search(pattern, name):
            return arch
    return None

def get_document_caption(apk_path):
    arch = detect_arch_from_filename(apk_path)
    wear = detect_ui_from_filename(apk_path) == 'Wear OS'
    debug = apk_path.lower().endswith("-debug.apk")
    if debug:
        if wear:
            return RichBlockCaption(text=["WearOS(非必要请勿下载)\nWear OS(do not download if not necessary)"])
        else:
            return RichBlockCaption(text=["手机端 (非必要请勿下载)\nMobile(do not download if not necessary)"])
    if arch is None:
        return RichBlockCaption(text=[RichTextBold("universal"), " (通用包/Universal Package)"])
    if arch == 'arm64-v8a':
        if wear:
            # Wear devices run 32-bit userspace on a 64-bit kernel, so the arm64 build is not the one to recommend.
            return RichBlockCaption(text=[RichTextBold(arch), " (仅 64 位用户空间设备)\n(64-bit userspace devices only)"])
        return RichBlockCaption(text=[RichTextBold(arch), " (推荐大多数设备安装)\n(Recommended for most of devices)"])
    if arch == 'armeabi-v7a' and wear:
        return RichBlockCaption(text=[RichTextBold(arch), " (推荐大多数 Wear 设备)\n(Recommended for most Wear devices)"])

    return RichBlockCaption(text=RichTextBold(arch))

UI_PATTERNS = {
    r'wear': 'Wear OS',
    # todo,not implemented yet
    # r'miuix': 'MiUIX',
    # r'md3': 'Material Design 3',
    # r'coui': 'COUI',
}


def detect_ui_from_filename(apk_path):
    name = Path(apk_path).name.lower()
    for pattern, ui in UI_PATTERNS.items():
        if re.search(pattern, name):
            return ui
    return None


def get_release_document_blocks(files):
    phone_docs, wear_docs = [], []
    debug_docs = []
    for file in files:
        path = Path(file)
        doc = InputRichBlockDocument(
            document=InputMediaDocument(media=path.resolve().as_uri()),
            caption=get_document_caption(file),
        )
        if path.name.lower().endswith("-debug.apk"):
            debug_docs.append(doc)
            continue
        if detect_ui_from_filename(path) == 'Wear OS':
            wear_docs.append(doc)
            continue
        phone_docs.append(doc)
    if wear_docs:
        phone_docs.append(InputRichBlockDetails(
            summary=RichTextBold("Wear OS"),
            blocks=wear_docs,
        ))
    if debug_docs:
        phone_docs.append(InputRichBlockDetails(
            summary=RichTextBold("Debug Builds"),
            blocks=debug_docs,
        ))
    return phone_docs


def check_environ():
    global CHAT_ID, MESSAGE_THREAD_ID, DEVELOPING_THREAD_ID
    if BOT_TOKEN is None:
        print("[-] Invalid BOT_TOKEN")
        exit(1)
    if CHAT_ID is None:
        print("[-] Invalid CHAT_ID")
        exit(1)
    else:
        try:
            CHAT_ID = int(CHAT_ID)
        except:
            pass
    if RUN_URL is None:
        print("[-] Invalid RUN_URL")
        exit(1)
    if TITLE is None:
        print("[-] Invalid TITLE")
        exit(1)
    if VERSION is None:
        print("[-] Invalid VERSION")
        exit(1)
    if BRANCH is None:
        print("[-] Invalid BRANCH")
        exit(1)
    if MESSAGE_THREAD_ID and MESSAGE_THREAD_ID != "":
        try:
            MESSAGE_THREAD_ID = int(MESSAGE_THREAD_ID)
        except:
            print("[-] Invalid MESSAGE_THREAD_ID")
            exit(1)
    else:
        MESSAGE_THREAD_ID = None
    if DEVELOPING_THREAD_ID and DEVELOPING_THREAD_ID != "":
        try:
            DEVELOPING_THREAD_ID = int(DEVELOPING_THREAD_ID)
        except:
            print("[-] Invalid DEVELOPING_THREAD_ID")
            exit(1)
    else:
        DEVELOPING_THREAD_ID = None
        
async def send_rich_message(bot: AsyncTeleBot, chat_id: int, rich_message: InputRichMessage, message_thread_id=None):
    try:
        await asyncio.sleep(random.uniform(0.2, 0.8))
        return await bot.send_rich_message(chat_id=chat_id, rich_message=rich_message, message_thread_id=message_thread_id)
    except ApiTelegramException as e:
        if e.error_code != 429:
            raise
        retry_after = e.result_json['parameters']['retry_after']
        print(f"[-] Hit Telegram flood limit, retrying after {retry_after} seconds...")
        await asyncio.sleep(retry_after)
        return await send_rich_message(bot, chat_id, rich_message, message_thread_id)

async def main():
    print("[+] Uploading to telegram")
    check_environ()
    await wait_for_bot_api()
    files = sys.argv[1:]
    print("[+] Files:", files)
    if len(files) <= 0:
        print("[-] No files to upload")
        exit(1)
    print("[+] Logging in Telegram with bot")
    bot = AsyncTeleBot(BOT_TOKEN)
    rich_message = get_rich_message()
    rich_message.blocks = get_release_document_blocks(files) + rich_message.blocks
    print("[+] Rich message: ")
    print("---")
    print(rich_message.to_json())
    print("---")
    print("[+] Sending")
    await send_rich_message(bot=bot, chat_id=CHAT_ID, rich_message=rich_message, message_thread_id=MESSAGE_THREAD_ID)
    if TITLE.lower() == "manager" and (BRANCH == "main" or GITHUB_REF_TYPE == "tag"):
        print("[+] Sending main branch updated message")
        await send_rich_message(bot=bot, chat_id=CHAT_ID, rich_message=get_main_updated_message(),
                                message_thread_id=DEVELOPING_THREAD_ID)
    print("[+] Done!")

if __name__ == "__main__":
    try:
        asyncio.run(main())
    except Exception as e:
        print(f"[-] An error occurred: {e}")
    finally:
        try:
            process.kill()
        except:
            pass
