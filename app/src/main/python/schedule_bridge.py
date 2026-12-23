"""new-school-sdk 的 Android 桥接适配层（Chaquopy 调用入口）——河南工业大学版。

在原版（梧州学院）基础上做了三处适配：
1. 主机与路径前缀改为河工大正方：jwglxt.haut.edu.cn /jwglxt；
2. 课表端点按候选依次尝试（河工大的可用写法与标准正方一致，驼峰 cxXsKb 返回 JSON）；
3. 返回体兼容两种形态：新版正方返回 JSON(kbList)，旧版返回 HTML 表格。
   两者都归一化为 course/place/teacher/campus/weeks_text/week_day/section/weeks_arr。

另外提供教务只读查询（端点来自开源项目 whliao5am/zfnew，已在河工大逐个实测）：
fetch_profile 学籍信息 / fetch_scores 成绩 / fetch_exams 考试安排 /
fetch_messages 教务消息（含调课提醒） / fetch_notices 通知列表 / fetch_notice_detail 通知详情 /
fetch_empty_rooms 空闲教室。
全部为只读查询，不向教务系统写入任何数据。

失败时把每个候选的状态与响应片段写进异常信息，App 的获取进度页可以直接看到原因。

性能策略（沿用原版）：
- 登录会话按账号缓存在进程内，跨候选学期/跨次同步复用；
- 会话失效时清缓存重登一次再试。
"""

import base64
import hashlib
import json
import os
import re
import time
from copy import deepcopy
from urllib.parse import quote, urljoin, urlsplit

import requests
from pyquery import PyQuery as pq

from school_sdk import SchoolClient
from school_sdk.PyRsa import RsaKey
from school_sdk.PyRsa.pyb64 import Base64
from school_sdk.config import URL_ENDPOINT


HOST = "jwglxt.haut.edu.cn"
BASE_PATH = "/jwglxt"
BASE = "https://" + HOST

SCHOOL_NAME = "河南工业大学"

# 课表端点候选，按命中概率排序。2026-11 用真实账号实测：
# 驼峰 xskbcx_cxXsKb / cxXsgrkb 返回 JSON(kbList)，全小写端点返回「警告提示」页。
_SCHEDULE_CANDIDATES = (
    BASE_PATH + "/kbcx/xskbcx_cxXsKb.html",
    BASE_PATH + "/kbcx/xskbcx_cxXsgrkb.html",
    BASE_PATH + "/kbcx/xskbcx_cxxsgrkb.html",
    BASE_PATH + "/kbcx/xskbcx_cxxskb.html",
    BASE_PATH + "/kbcx/xskbcx_cxkbxx.html",
)

# 首页第五区块即校历面板：$("#area_five").load("/xtgl/index_cxAreaFive.html")
_CAL_PATHS = (
    BASE + BASE_PATH + "/xtgl/index_cxAreaFive.html",
    BASE + BASE_PATH + "/xtgl/index_cxAreaFive.html?localeKey=zh_CN",
)
# 校历标题形如：2026-2027学年1学期(2026-09-07至2027-01-17)
_CAL_RE = re.compile(r"(\d{4})-(\d{4})学年\s*(\d+)\s*学期\s*[（(]\s*(\d{4}-\d{1,2}-\d{1,2})\s*至")

_USER_CACHE = {}

# 全局 WebVPN 自动代理票据（校外直连失败时由 Kotlin 侧注入 my_client_ticket）
_WEBVPN_TICKET = ""
_WEBVPN_KEY = "0b1cb319285fffc4bb476a5a035af054"


def set_webvpn_ticket(ticket: str):
    """Kotlin 侧注入或清空当前进程使用的 WebVPN 会话票据。"""
    global _WEBVPN_TICKET
    _WEBVPN_TICKET = (ticket or "").strip()


def _encode_vpn_seg(raw: str) -> str:
    dots = "".join("." + str(ord(ch) + ord(_WEBVPN_KEY[i % 32])) for i, ch in enumerate(raw))
    return base64.b64encode(dots.encode("ascii")).decode("ascii")


def _to_webvpn_url(url: str) -> str:
    if not url or not _WEBVPN_TICKET:
        return url
    try:
        sp = urlsplit(url)
        host = (sp.hostname or "").lower()
        # 仅代理校内业务主机（jwglxt / portal），mapp 统一认证自身走公网，webvpn 不二次嵌套
        if host not in ("jwglxt.haut.edu.cn", "portal.haut.edu.cn"):
            return url
        host_port = f"{host}:{sp.port}" if sp.port and not ((sp.scheme == "https" and sp.port == 443) or (sp.scheme == "http" and sp.port == 80)) else host
        path = sp.path or "/"
        query = f"?{sp.query}" if sp.query else ""
        return f"https://webvpn.haut.edu.cn/webvpn/{_encode_vpn_seg('https')}/{_encode_vpn_seg(host_port)}{path}{query}"
    except Exception:
        return url


def _wrap_webvpn_session(sess: requests.Session) -> requests.Session:
    """为 requests.Session 挂载按需 WebVPN 重写钩子：默认直连，有票据时自动改写内网域名并附带票据 Cookie。"""
    if getattr(sess, "_webvpn_wrapped", False):
        return sess
    orig_request = sess.request

    def wrapped_request(method, url, *args, **kwargs):
        ticket = _WEBVPN_TICKET
        target_url = _to_webvpn_url(str(url)) if ticket else str(url)
        if ticket and target_url != str(url):
            sess.cookies.set("my_client_ticket", ticket, domain="haut.edu.cn", path="/")
            kwargs.setdefault("verify", False)
        return orig_request(method, target_url, *args, **kwargs)

    sess.request = wrapped_request
    sess._webvpn_wrapped = True
    return sess

# 会话持久化：进程被杀后仍能复用，避免每次冷启动都重新登录（也少一次风控暴露）
_STORAGE_DIR = ""
_SESSION_MAX_AGE = 14 * 24 * 3600
_SESSION_CHECK_PATH = BASE_PATH + "/xtgl/index_initMenu.html?jsdm=xs"


def set_storage_dir(path: str):
    """Kotlin 侧传入可写目录（App 私有 files 目录下），用于保存会话 Cookie。"""
    global _STORAGE_DIR
    try:
        os.makedirs(path, exist_ok=True)
        _STORAGE_DIR = path
    except Exception:
        _STORAGE_DIR = ""


def _session_path(account: str) -> str:
    if not _STORAGE_DIR:
        return ""
    tag = hashlib.sha1(account.strip().encode("utf-8")).hexdigest()[:16]
    return os.path.join(_STORAGE_DIR, "s_" + tag + ".json")


def _auth_mode_path(account: str) -> str:
    if not _STORAGE_DIR:
        return ""
    tag = hashlib.sha1(account.strip().encode("utf-8")).hexdigest()[:16]
    return os.path.join(_STORAGE_DIR, "m_" + tag + ".txt")


def _load_auth_mode(account: str) -> str:
    path = _auth_mode_path(account)
    if path and os.path.exists(path):
        try:
            mode = open(path, encoding="utf-8").read().strip()
            if mode in ("direct", "portal"):
                return mode
        except Exception:
            pass
    s_path = _session_path(account)
    if s_path and os.path.exists(s_path):
        try:
            mode = (json.load(open(s_path, encoding="utf-8")).get("auth_mode") or "").strip()
            if mode in ("direct", "portal"):
                return mode
        except Exception:
            pass
    return "direct"


def _save_auth_mode(account: str, mode: str):
    path = _auth_mode_path(account)
    if not path or mode not in ("direct", "portal"):
        return
    try:
        with open(path, "w", encoding="utf-8") as f:
            f.write(mode)
    except Exception:
        pass


def _save_session(account: str, user, auth_mode: str = "direct"):
    path = _session_path(account)
    if not path:
        return
    try:
        jar = user.get_cookies() if hasattr(user, "get_cookies") else getattr(user._http, "cookies", None)
        if jar is None:
            return
        pairs = {c.name: c.value for c in jar}
        if not pairs:
            return
        payload = {
            "cookies": "; ".join(f"{k}={v}" for k, v in pairs.items()),
            "saved_at": int(time.time()),
            "auth_mode": auth_mode,
        }
        tmp = path + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump(payload, f)
        os.replace(tmp, path)
    except Exception:
        pass


def _load_session(account: str) -> tuple:
    path = _session_path(account)
    if not path or not os.path.exists(path):
        return "", "direct"
    try:
        with open(path, encoding="utf-8") as f:
            data = json.load(f)
        if int(data.get("saved_at") or 0) + _SESSION_MAX_AGE < int(time.time()):
            return "", "direct"
        return (data.get("cookies") or "").strip(), (data.get("auth_mode") or "direct").strip()
    except Exception:
        return "", "direct"


def _drop_session(account: str):
    path = _session_path(account)
    if path and os.path.exists(path):
        try:
            os.remove(path)
        except Exception:
            pass


def _session_alive(user) -> bool:
    """请求首页判断会话是否还有效：登录页会带 id="yhm" 输入框。"""
    try:
        res = user.get(BASE + _SESSION_CHECK_PATH + "&_t=%d" % int(time.time() * 1000), timeout=15)
        text = res.text or ""
        if res.status_code != 200 or len(text) < 500:
            return False
        return 'id="yhm"' not in text
    except Exception:
        return False


def _new_school():
    return _WebVpnSchoolClient(
        HOST,
        port=443,
        ssl=True,
        exist_verify=False,
        timeout=20,
        url_endpoints=URL_ENDPOINTS,
    )


class _WebVpnSchoolClient(SchoolClient):
    """在 school_sdk 会话创建时挂载 WebVPN 代理钩子，其余行为完全保持原样。"""

    def user_login_with_cookies(self, cookies, **kwargs):
        u = super().user_login_with_cookies(cookies, **kwargs)
        _wrap_webvpn_session(u._http)
        return u

    def user_login(self, account: str, password: str, **kwargs):
        u = super().user_login(account, password, **kwargs)
        _wrap_webvpn_session(u._http)
        return u


def _normalize_haut_url(url: str) -> str:
    """校内单点响应常返回 http://...:443/...，统一升为 https 并剥掉冗余 :443。"""
    if not url:
        return ""
    u = url.strip()
    u = re.sub(r"^http://(portal|mapp|jwglxt)\.haut\.edu\.cn(?::443)?", r"https://\1.haut.edu.cn", u, flags=re.I)
    u = re.sub(r"^https://(portal|mapp|jwglxt)\.haut\.edu\.cn:443", r"https://\1.haut.edu.cn", u, flags=re.I)
    return u


def _extract_input_val(html: str, name: str) -> str:
    for tag in re.findall(r"<input\b[^>]*>", html or "", flags=re.I):
        if re.search(rf'\bname\s*=\s*["\']{re.escape(name)}["\']', tag, flags=re.I):
            m = re.search(r'\bvalue\s*=\s*["\']([^"\']*)["\']', tag, flags=re.I)
            if m:
                return m.group(1)
    return ""


def _follow_sso_hops(session: requests.Session, start_url: str, max_hops: int = 10):
    """手控跟随 30x、HTML meta refresh 与 JS window.location，确保跨站 Cookie 完整落地。"""
    url = _normalize_haut_url(start_url)
    last_resp = None
    for _ in range(max_hops):
        if not url:
            break
        resp = session.get(url, allow_redirects=False, timeout=15)
        last_resp = resp
        if 300 <= resp.status_code < 400:
            loc = resp.headers.get("Location") or ""
            if not loc:
                break
            url = _normalize_haut_url(urljoin(url, loc))
            continue
        body = resp.text or ""
        if len(body) < 4000:
            js_loc = re.search(
                r'(?:window\.)?location(?:\.href)?\s*=\s*["\']([^"\']+)["\']',
                body,
                flags=re.I,
            )
            if js_loc:
                next_url = _normalize_haut_url(urljoin(url, js_loc.group(1)))
                if next_url and next_url != url:
                    url = next_url
                    continue
            meta_loc = re.search(
                r'<meta[^>]+http-equiv\s*=\s*["\']refresh["\'][^>]+content\s*=\s*["\'][^"\']*url\s*=\s*([^"\';>\s]+)',
                body,
                flags=re.I,
            )
            if meta_loc:
                next_url = _normalize_haut_url(urljoin(url, meta_loc.group(1)))
                if next_url and next_url != url:
                    url = next_url
                    continue
        break
    return last_resp


def _collect_jw_entries(obj, out: list):
    """递归遍历门户应用树 JSON，提取 URL 含 jwglxt 或名称含「教务」的入口。"""
    if isinstance(obj, list):
        for item in obj:
            _collect_jw_entries(item, out)
        return
    if not isinstance(obj, dict):
        return
    name = str(
        obj.get("appOrSystemName")
        or obj.get("pcModulesName")
        or obj.get("name")
        or obj.get("title")
        or ""
    )
    url = str(
        obj.get("appOrSystemUrl")
        or obj.get("url")
        or obj.get("pcUrl")
        or obj.get("linkUrl")
        or obj.get("linksUrl")
        or ""
    ).strip()
    if url and ("jwgl" in url.lower() or "教务" in name):
        out.append({
            "url": url,
            "id": str(obj.get("appOrSystemId") or obj.get("id") or obj.get("appId") or obj.get("pcAccessAppId") or ""),
            "type": str(obj.get("appOrSystemType") or obj.get("type") or obj.get("pcAccessCategory") or obj.get("appType") or ""),
        })
    for v in obj.values():
        if isinstance(v, (dict, list)):
            _collect_jw_entries(v, out)


def _extract_jw_cookie_str(sess: requests.Session) -> str:
    """只提取 jwglxt.haut.edu.cn 与根域 Cookie，避免 mapp/portal 的同名 JSESSIONID 覆盖教务会话。"""
    pairs = {}
    for c in sess.cookies:
        dom = (c.domain or "").lstrip(".").lower()
        if dom == "haut.edu.cn":
            pairs[c.name] = c.value
    for c in sess.cookies:
        dom = (c.domain or "").lstrip(".").lower()
        if dom == HOST.lower():
            pairs[c.name] = c.value
    return "; ".join(f"{k}={v}" for k, v in pairs.items())


def _login_direct(account: str, password: str):
    """直接走正方教务登录并严格校验页面结果，避免 school_sdk 误判含「请」字的错误页为登录成功。"""
    user = _new_school().user_login_with_cookies("", account=account)
    slogin_url = BASE + BASE_PATH + "/xtgl/login_slogin.html"
    pubkey_url = BASE + BASE_PATH + "/xtgl/login_getPublicKey.html"

    login_page = user.get(slogin_url, timeout=15)
    csrf = pq(login_page.text or "")("#csrftoken").attr("value") or ""

    ts = int(time.time() * 1000)
    pk_resp = user.get(pubkey_url, params={"time": ts, "_": ts}, timeout=12)
    pk_json = pk_resp.json()
    modulus = pk_json.get("modulus") or ""
    exponent = pk_json.get("exponent") or ""
    if not modulus or not exponent:
        raise RuntimeError("教务登录公钥获取失败")

    b64 = Base64()
    rsa_key = RsaKey()
    rsa_key.set_public(b64.b64tohex(modulus), b64.b64tohex(exponent))
    enc_mm = b64.hex2b64(rsa_key.rsa_encrypt(password))

    post_resp = user.post(
        slogin_url,
        params={"time": int(time.time() * 1000)},
        data={
            "csrftoken": csrf,
            "language": "zh_CN",
            "yhm": account,
            "mm": enc_mm,
            "yzm": "",
        },
        timeout=15,
    )
    body = post_resp.text or ""
    if 'id="yhm"' in body or _looks_like_login(body):
        tips = re.sub(r"\s+", " ", pq(body)("#tips").text() or "").strip()
        raise RuntimeError(tips or "教务系统用户名或密码不正确")

    if not _session_alive(user):
        raise RuntimeError("教务系统账号或密码错误")
    return user


def _login_via_portal(account: str, password: str):
    """通过河工大统一身份认证（jwglxt /sso/jhlogin → mapp CAS → 教务 SSO）登录。"""
    portal_base = "https://portal.haut.edu.cn/portal-pc"
    cas_url = "https://mapp.haut.edu.cn/cas/login"
    jh_login_url = BASE + "/sso/jhlogin"
    jh_service = "http://jwglxt.haut.edu.cn/sso/jhlogin"

    sess = _wrap_webvpn_session(requests.Session())
    sess.verify = False
    sess.headers.update({
        "User-Agent": (
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36"
        ),
        "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
    })

    enc_pwd = (
        password
        if password.startswith("{gilight}_")
        else "{gilight}_" + base64.b64encode(password.encode("utf-8")).decode("ascii")
    )

    # 1) 经教务 /sso/jhlogin 进入 CAS 登录页，确保 service 与回调域名一致
    cas_resp = _follow_sso_hops(sess, jh_login_url)
    cas_page_url = _normalize_haut_url(getattr(cas_resp, "url", "") or f"{cas_url}?service={quote(jh_service, safe='')}")
    cas_html = (cas_resp.text if cas_resp is not None else "") or ""

    lt = _extract_input_val(cas_html, "lt")
    execution = _extract_input_val(cas_html, "execution")
    if not lt or not execution:
        cas_fallback_resp = sess.get(f"{cas_url}?service={quote(jh_service, safe='')}", timeout=12)
        cas_page_url = _normalize_haut_url(cas_fallback_resp.url or cas_url)
        cas_html = cas_fallback_resp.text or ""
        lt = lt or _extract_input_val(cas_html, "lt")
        execution = execution or _extract_input_val(cas_html, "execution")
    if not lt or not execution:
        raise RuntimeError("统一认证登录参数获取失败")

    m_act = re.search(r'<form[^>]*id=["\']fm1["\'][^>]*action=["\']([^"\']+)["\']', cas_html, flags=re.I)
    post_url = _normalize_haut_url(
        urljoin(cas_page_url, m_act.group(1))
        if m_act
        else f"{cas_url}?service={quote(jh_service, safe='')}"
    )

    # 2) 提交 CAS 登录：错误密码停在登录页带 #msg；成功 302 携带 ST 回跳 /sso/jhlogin
    cas_post = sess.post(
        post_url,
        data={
            "username": account,
            "password": enc_pwd,
            "lt": lt,
            "execution": execution,
            "_eventId": "submit",
        },
        allow_redirects=False,
        timeout=15,
    )
    cas_body = cas_post.text or ""
    if cas_post.status_code == 200 and ('name="password"' in cas_body or 'id="msg"' in cas_body):
        err_msg = re.sub(r"\s+", " ", pq(cas_body)("#msg").text() or "").strip()
        raise RuntimeError(err_msg or "统一身份认证用户名或密码错误")

    if 300 <= cas_post.status_code < 400 and cas_post.headers.get("Location"):
        _follow_sso_hops(sess, urljoin(post_url, cas_post.headers["Location"]))
    else:
        js_redir = re.search(
            r'(?:window\.)?location(?:\.href)?\s*=\s*["\']([^"\']+)["\']',
            cas_body,
            flags=re.I,
        )
        if js_redir:
            _follow_sso_hops(sess, urljoin(post_url, js_redir.group(1)))

    cookie_str = _extract_jw_cookie_str(sess)
    if cookie_str:
        client_user = _new_school().user_login_with_cookies(cookie_str, account=account)
        if _session_alive(client_user):
            return client_user

    # 3) 主跳未建好教务会话时，借已建立的 CAS TGC 尝试门户入口与兜底单点入口
    user_info = {}
    try:
        _follow_sso_hops(sess, portal_base + "/login/pcLogin")
        info_resp = sess.post(portal_base + "/myCenter/getMemberInfoForCurrentMember", timeout=10)
        if info_resp.status_code == 200 and info_resp.text.strip().startswith("{"):
            user_info = info_resp.json().get("obj") or {}
    except Exception:
        pass

    discovered = []
    for endpoint, data, ctype in (
        ("/modelApp/getAllModelApp", {"pCModulesCode": "integrateApp"}, "form"),
        ("/myCenter/getModelAppTreeForCurrentMemberByPCModulesCode", "applicationCenter", "json"),
        ("/myCenter/getModelAppTreeForCurrentMemberByPCModulesCode", "hotApp", "json"),
    ):
        try:
            if ctype == "json":
                r = sess.post(
                    portal_base + endpoint,
                    data=data,
                    headers={"Content-Type": "application/json"},
                    timeout=10,
                )
            else:
                r = sess.post(portal_base + endpoint, data=data, timeout=10)
            if r.status_code == 200 and r.text.strip().startswith("{"):
                _collect_jw_entries(r.json(), discovered)
        except Exception:
            continue

    candidate_urls = [
        jh_login_url,
        f"{cas_url}?service={quote(jh_service, safe='')}",
    ]
    for entry in discovered:
        link = entry["url"]
        app_id = entry["id"]
        app_type = entry["type"]
        if "{memberAesEncrypt}" in link and app_id:
            try:
                enc_r = sess.post(portal_base + "/app/enAppUser", data={"appId": app_id}, timeout=8)
                enc_val = (enc_r.json().get("obj") or "") if enc_r.status_code == 200 else ""
                if enc_val:
                    link = link.replace("{memberAesEncrypt}", quote(str(enc_val), safe=""))
            except Exception:
                pass
        if isinstance(user_info, dict):
            link = link.replace("{memberid}", str(user_info.get("memberUsername") or account))
            link = link.replace("{memberPwd}", str(user_info.get("memberPwd") or ""))
            link = link.replace("{quicklyTicket}", str(user_info.get("quicklyTicket") or ""))
        if app_id:
            try:
                int_r = sess.post(
                    portal_base + "/login/queryNonstandardIntegrateById",
                    data={"integrateAppId": app_id, "integrateType": app_type},
                    timeout=8,
                )
                attrs = (int_r.json().get("attributes") or {}) if int_r.status_code == 200 else {}
                if isinstance(attrs, dict) and attrs.get("integrate_url"):
                    candidate_urls.append(str(attrs["integrate_url"]))
            except Exception:
                pass
        candidate_urls.append(link)

    candidate_urls.extend([
        f"{cas_url}?service={quote(BASE + '/sso/jziotlogin', safe='')}",
        f"{cas_url}?service={quote(BASE + '/sso/zfiotlogin', safe='')}",
        f"{cas_url}?service={quote(BASE + BASE_PATH + '/xtgl/index_initMenu.html', safe='')}",
    ])

    seen = set()
    for cand in candidate_urls:
        norm = _normalize_haut_url(cand)
        if not norm or norm in seen:
            continue
        seen.add(norm)
        try:
            _follow_sso_hops(sess, norm)
            cookie_str = _extract_jw_cookie_str(sess)
            if not cookie_str:
                continue
            client_user = _new_school().user_login_with_cookies(cookie_str, account=account)
            if _session_alive(client_user):
                return client_user
        except Exception:
            continue

    raise RuntimeError("统一认证已通过，但教务系统单点会话建立失败")


def get_user(account: str, password: str):
    """取会话：进程缓存 → 磁盘 Cookie → 教务直连 / 统一认证双通道自动兼容。"""
    clean_account = account.strip()
    user = _USER_CACHE.get(account) or _USER_CACHE.get(clean_account)
    if user is not None:
        print("[ZF] 复用进程内会话")
        return user

    saved_cookies, _saved_mode = _load_session(account)
    if saved_cookies:
        try:
            restored = _new_school().user_login_with_cookies(saved_cookies, account=account)
            if _session_alive(restored):
                _USER_CACHE[account] = restored
                print("[ZF] 复用磁盘会话（免登录）")
                return restored
            print("[ZF] 磁盘会话已失效，需要重新登录")
        except Exception as exc:
            print("[ZF] 磁盘会话恢复失败：%s" % exc)
        _drop_session(account)

    if not password:
        raise RuntimeError("登录已失效，请重新登录")

    preferred = _load_auth_mode(account)
    channels = ["portal", "direct"] if preferred == "portal" else ["direct", "portal"]

    errors = []
    for mode in channels:
        try:
            user = (
                _login_via_portal(clean_account, password)
                if mode == "portal"
                else _login_direct(clean_account, password)
            )
            _USER_CACHE[account] = user
            _save_session(account, user, auth_mode=mode)
            _save_auth_mode(account, mode)
            print("[ZF] 登录成功（渠道=%s），会话已存盘" % mode)
            return user
        except Exception as exc:
            raw_msg = str(exc).strip() or exc.__class__.__name__
            label = "统一认证" if mode == "portal" else "教务直连"
            print("[ZF] %s登录失败：%s" % (label, raw_msg))
            errors.append(f"{label}：{raw_msg}")

    if errors and all(
        any(k in e for k in ("密码", "用户名", "账号", "不正确", "错误"))
        and not any(k in e for k in ("单点", "超时", "网络", "公钥", "参数"))
        for e in errors
    ):
        raise RuntimeError("账号或密码错误（已尝试教务系统与统一身份认证）")
    raise RuntimeError("；".join(errors))


def invalidate_user(account: str):
    """会话被判失效：内存与磁盘一起清，下次 get_user 会重新登录。"""
    _USER_CACHE.pop(account, None)
    _drop_session(account)

# 正方学期编码：第 1/2/3 学期 → 3 / 12 / 16
TERM_CODE = {1: "3", 2: "12", 3: "16"}

# 作息（仅用于 SDK 内部时间推导；App 内的上课时间以设置页为准，可自行修改）
# 与河工大默认作息一致：上午 4 节、下午 4 节、晚上 2 节，共 10 节。
SCHEDULE_TIME = {
    "1": [8, 30], "2": [9, 20], "3": [10, 25], "4": [11, 15],
    "5": [14, 30], "6": [15, 20], "7": [16, 25], "8": [17, 15],
    "9": [19, 30], "10": [20, 20],
}

_DAY_MAP = {"一": 1, "二": 2, "三": 3, "四": 4, "五": 5, "六": 6, "日": 7, "天": 7}
_DAY_RE = re.compile(r"(?:星期|周)\s*([一二三四五六日天])")
_DIVIDER_RE = re.compile(r"^[-—=*]{4,}$")


def _prefix_endpoints(value):
    """SDK 默认端点不带 /jwglxt 前缀，正方部署在 /jwglxt 下。"""
    if isinstance(value, dict):
        return {key: _prefix_endpoints(item) for key, item in value.items()}
    if isinstance(value, str) and value.startswith("/"):
        return BASE_PATH + value
    return value


URL_ENDPOINTS = _prefix_endpoints(deepcopy(URL_ENDPOINT))


def _fetch_term_start(user, year: int, term: int) -> str:
    """只接受与请求学期一致的校历开学日期。"""
    for url in _CAL_PATHS:
        try:
            resp = user.get(url, timeout=10)
            m = _CAL_RE.search(resp.text or "")
            if m and int(m.group(1)) == int(year) and int(m.group(3)) == int(term):
                return m.group(4)
        except Exception:
            continue
    return ""


# ---------------------------------------------------------------- 解析工具

def _weeks(zcd) -> list:
    """周次文本 → 周次列表。支持 1-16周 / 1-15(单) / 2-16(双) / 1,3,5周 / 0-1 位串。"""
    if zcd is None:
        return []
    if isinstance(zcd, (list, tuple)):
        return sorted({int(w) for w in zcd if str(w).isdigit() and int(w) > 0})
    text = str(zcd).strip()
    if not text:
        return []
    if re.fullmatch(r"[01]{8,}", text):  # 位串：下标 i 表示第 i+1 周
        return [i + 1 for i, ch in enumerate(text) if ch == "1"]
    text = text.replace("（", "(").replace("）", ")").replace("，", ",")
    out = set()
    for token in re.split(r"[,、;；\s]+", text):
        token = token.replace("第", "")
        if not token:
            continue
        odd = "(单" in token
        even = "(双" in token
        m = re.search(r"(\d+)\s*(?:[-~—至]\s*(\d+))?", token)
        if not m:
            continue
        a = int(m.group(1))
        b = int(m.group(2)) if m.group(2) else a
        if b < a:
            a, b = b, a
        for w in range(a, b + 1):
            if odd and w % 2 == 0:
                continue
            if even and w % 2 == 1:
                continue
            out.add(w)
    return sorted(out)


def _section(jcs, jc=""):
    """节次 → (起始节, 结束节)。支持 "1-2" / "1,2" / "0102" / "3"。"""
    text = str(jcs or "").strip()
    if not text:
        return None
    digits_only = re.sub(r"\D", "", text)
    nums = [int(x) for x in re.findall(r"\d+", text)]
    if not nums:
        return None
    if text == digits_only and len(digits_only) == 4 and len(nums) == 1:
        v = nums[0]
        a, b = v // 100, v % 100
    else:
        a, b = nums[0], nums[-1]
    if a < 1 or b < 1:
        return None
    return (min(a, b), max(a, b))


def _text_lines(fragment: str):
    """片段 → 文本行。<br> 与块级闭合标签视为换行。注意不能用 pyquery 的 .text()，
    它会把空白（含换行）折叠成空格，纯文本单元格的多个字段会粘在一起。"""
    s = re.sub(r"(?i)<br\s*/?>", "\n", fragment or "")
    s = re.sub(r"(?i)</(?:div|p|li|tr|td|th)>", "\n", s)
    if not s.strip():
        return []
    root = pq(s)[0]
    text = "".join(root.itertext())
    text = text.replace("\xa0", " ")
    return [x.strip() for x in text.split("\n") if x.strip()]


def _clean_name(name: str) -> str:
    return re.sub(r"^[（(]\s*\d+\s*[）)]\s*", "", name or "").strip()


def _room_guess(line: str) -> bool:
    return bool(re.search(r"楼|室|馆|场|区|厅|栋|中心|教\d|实验", line)) and "周" not in line


# ---------------------------------------------------------------- JSON 返回

def _normalize_json(data: dict, account: str):
    """新版正方：{xsxx:{XM,BJMC}, kbList:[{kcmc,xqj,jcs,zcd,xm,cdmc,xqmc}]}"""
    info = data.get("xsxx") or {}
    rows = data.get("kbList")
    if not isinstance(rows, list):
        rows = []
    courses = []
    for row in rows:
        if not isinstance(row, dict):
            continue
        name = _clean_name(str(row.get("kcmc") or row.get("kcmcDisplay") or "").strip())
        if not name:
            continue
        try:
            day = int(str(row.get("xqj") or row.get("xq") or 0).strip() or 0)
        except ValueError:
            day = 0
        if day < 1 or day > 7:
            continue
        sec = _section(row.get("jcs"), row.get("jc"))
        if sec is None:
            continue
        weeks = _weeks(row.get("zcd"))
        if not weeks:
            continue
        courses.append({
            "course": name,
            "place": str(row.get("cdmc") or "").strip(),
            "teacher": str(row.get("xm") or "").strip(),
            "campus": str(row.get("xqmc") or "").strip(),
            "weeks_text": str(row.get("zcd") or ""),
            "week_day": day,
            "section": f"{sec[0]}-{sec[1]}",
            "weeks_arr": weeks,
        })
    return {
        "username": str(info.get("XM") or "").strip() or account,
        "class_name": str(info.get("BJMC") or "").strip(),
        "courses": courses,
    }


# ---------------------------------------------------------------- HTML 返回（旧版课表页）

def _table_grid(table):
    """还原带 rowspan/colspan 的表格网格：grid[r][c] = td 元素。"""
    rows = [tr for tr in table("tr").items() if _inside(tr, table)]
    occupied = set()
    grid = []
    for r, tr in enumerate(rows):
        line = []
        c = 0
        for td in tr("td, th").items():
            while (r, c) in occupied:
                c += 1
            try:
                rs = int(td.attr("rowspan") or 1)
                cs = int(td.attr("colspan") or 1)
            except ValueError:
                rs, cs = 1, 1
            rs, cs = max(1, rs), max(1, cs)
            for i in range(rs):
                for j in range(cs):
                    occupied.add((r + i, c + j))
            while len(line) <= c:
                line.append(None)
            line[c] = td
            c += cs
        grid.append(line)
    return grid


def _inside(child, ancestor) -> bool:
    node = child.parent()
    while node is not None and len(node):
        if node == ancestor:
            return True
        if (node[0].tag if hasattr(node[0], "tag") else "") in ("table", "html"):
            return False
        node = node.parent()
    return False


def _parse_cell(td, day, from_sec, to_sec):
    blocks = td("[class*=kbcontent]")
    if blocks:
        return [_course_from_block(b, day, from_sec, to_sec) for b in blocks.items()]
    buf = []
    out = []
    for line in _text_lines(td.html() or ""):
        if _DIVIDER_RE.match(line):
            if buf:
                out.append(_course_from_lines(buf, day, from_sec, to_sec))
                buf = []
        else:
            buf.append(line)
    if buf:
        out.append(_course_from_lines(buf, day, from_sec, to_sec))
    return out


def _course_from_block(block, day, from_sec, to_sec):
    def ft(title):
        el = block(f'font[title^="{title}"]')
        return (el.text() or "").strip() if el else ""
    return _course_from_lines(
        _text_lines(block.html() or ""), day, from_sec, to_sec,
        teacher=ft("老师"), weeks_text=ft("周次"), place=ft("教室"),
    )


def _course_from_lines(lines, day, from_sec, to_sec, teacher="", weeks_text="", place=""):
    if not lines:
        return None
    name = _clean_name(lines[0])
    if not name or _DIVIDER_RE.match(name):
        return None
    for line in lines[1:]:
        if not weeks_text and "周" in line and re.search(r"\d", line):
            weeks_text = line
            continue
        if not place and _room_guess(line):
            place = line
            continue
        if not teacher and re.fullmatch(r"[\u4e00-\u9fa5·]{2,8}", line):
            teacher = line
    weeks = _weeks(weeks_text)
    if not weeks:
        return None
    return {
        "course": name,
        "place": place,
        "teacher": teacher,
        "campus": "",
        "weeks_text": weeks_text,
        "week_day": day,
        "section": f"{from_sec}-{to_sec}",
        "weeks_arr": weeks,
    }


def _normalize_html(text: str, account: str):
    doc = pq(text)
    best, best_score = None, 0
    for table in doc("table").items():
        plain = (table.text() or "")
        score = sum(3 for d in "一二三四五" if (("星期" + d) in plain or ("周" + d) in plain))
        if "kbcontent" in (table.html() or ""):
            score += 4
        if table.attr("id") in ("kbtable", "kblist_table"):
            score += 4
        if score > best_score:
            best, best_score = table, score
    if best is None or best_score < 6:
        return None

    grid = _table_grid(best)
    head, day_map = -1, {}
    for r, line in enumerate(grid):
        found = {}
        for c, td in enumerate(line):
            if td is None:
                continue
            m = _DAY_RE.search((td.text() or "").replace(" ", ""))
            if m:
                found[c] = _DAY_MAP[m.group(1)]
        if len(found) >= 5:
            head, day_map = r, found
            break
    if head < 0:
        return None

    first_day_col = min(day_map)
    courses, prev_from, prev_to, prev_td = [], None, None, None
    for r in range(head + 1, len(grid)):
        from_sec, to_sec, owner = None, None, None
        for c in range(first_day_col):
            td = grid[r][c] if c < len(grid[r]) else None
            if td is None:
                continue
            if td is prev_td:
                from_sec, to_sec, owner = prev_from, prev_to, td
                break
            nums = [int(x) for x in re.findall(r"\d+", (td.text() or ""))]
            nums = [n for n in nums if 1 <= n <= 30]
            if nums:
                # 节次列写 "01-02" 表示这一行覆盖两节
                from_sec, to_sec, owner = nums[0], max(nums), td
                break
        if from_sec is None:
            from_sec = (prev_to or prev_from or 0) + 1
        if to_sec is None or to_sec < from_sec:
            to_sec = from_sec
        prev_from, prev_to, prev_td = from_sec, to_sec, owner
        for c in range(first_day_col, len(grid[r])):
            td = grid[r][c] if c < len(grid[r]) else None
            if td is None or c not in day_map or not (td.text() or "").strip():
                continue
            try:
                span = max(1, int(td.attr("rowspan") or 1))
            except ValueError:
                span = 1
            row_to = max(to_sec, from_sec + span - 1)
            for item in _parse_cell(td, day_map[c], from_sec, row_to):
                if item:
                    courses.append(item)

    seen, unique = set(), []
    for c in courses:
        key = (c["course"], c["week_day"], c["section"], c["weeks_text"])
        if key in seen:
            continue
        seen.add(key)
        unique.append(c)
    return {
        "username": account,
        "class_name": "",
        "courses": unique,
    }


# ---------------------------------------------------------------- 主流程

def _looks_like_login(text: str) -> bool:
    """正方每个页面都带 csrftoken，不能拿它判断掉登录。

    登录表单一定有账号输入框 id="yhm"（或登录页地址），只认这两个。
    """
    t = text or ""
    return 'id="yhm"' in t or "login_slogin" in t


def _snippet(text: str, n: int = 160) -> str:
    plain = re.sub(r"\s+", " ", pq(text or "").text() or "").strip()
    return plain[:n] if plain else "(空响应)"


def fetch_schedule(account: str, password: str, year: int, term: int, want_term_start: bool = False) -> str:
    """登录并返回归一化课表 JSON；want_term_start 时附带校历开学日期（term_start 字段）。"""
    if not account:
        raise ValueError("账号不能为空")
    year, term = int(year), int(term)
    xqm = TERM_CODE.get(term)
    if xqm is None:
        raise ValueError(f"未知学期: {term}")

    user = get_user(account, password)
    result, trail = _request_schedule(user, account, year, xqm)
    if result == "RELOGIN":
        # 会话可能已过期：清缓存重新登录一次再试
        invalidate_user(account)
        user = get_user(account, password)
        result, trail = _request_schedule(user, account, year, xqm)
    if not isinstance(result, dict):
        raise RuntimeError("课表接口没有返回可识别的课程数据。" + trail)

    term_start = _fetch_term_start(user, year, term) if want_term_start else ""
    return json.dumps(
        {
            "username": result.get("username") or account,
            "class_name": result.get("class_name") or "",
            "year": year,
            "term": term,
            "term_start": term_start,
            "updated_at": int(time.time() * 1000),
            "courses": result.get("courses", []),
        },
        ensure_ascii=False,
    )


def _request_schedule(user, account: str, year: int, xqm: str):
    """依次尝试候选端点。返回 (归一化结果 | "RELOGIN", 诊断串)。"""
    trail = []
    for path in _SCHEDULE_CANDIDATES:
        params = {"gnmkdm": "N2151", "su": account}
        data = {"xnm": year, "xqm": xqm, "kzlx": "ck"}
        try:
            res = user.post(url=path, params=params, data=data, timeout=20)
        except Exception as e:  # 网络层错误：记录后尝试下一个候选
            trail.append(f"{path.split('/')[-1]} 请求异常: {e}")
            continue
        text = res.text or ""
        name = path.split("/")[-1]
        if _looks_like_login(text):
            trail.append(f"{name} 会话失效")
            return "RELOGIN", "；".join(trail)
        stripped = text.lstrip()
        if stripped.startswith("{") or stripped.startswith("["):
            try:
                data_json = res.json()
            except ValueError:
                trail.append(f"{name} HTTP {res.status_code} JSON 解析失败: {_snippet(text)}")
                continue
            result = _normalize_json(data_json, account)
            if result["courses"]:
                print(f"[HAUT] 命中 JSON 端点 {name}，课程 {len(result['courses'])} 条")
                return result, ""
            trail.append(f"{name} HTTP {res.status_code} JSON 无课程(kbList={len(data_json.get('kbList') or [])})")
            continue
        if "<table" in text.lower():
            result = _normalize_html(text, account)
            if result and result["courses"]:
                print(f"[HAUT] 命中 HTML 端点 {name}，课程 {len(result['courses'])} 条")
                return result, ""
            trail.append(f"{name} HTTP {res.status_code} 含表格但未解析出课程: {_snippet(text)}")
            continue
        trail.append(f"{name} HTTP {res.status_code} {len(text)}B: {_snippet(text)}")
    return None, "；".join(trail)


# ---------------------------------------------------------------- 教务只读查询
# 端点来自开源项目 whliao5am/zfnew（新版正方教务 API）。2026-11 用真实账号在河工大逐个实测：
#   学籍信息 xsgrxxwh_cxXsgrxx.html   HTML，字段为 label + div#col_xxx > p
#   成绩    cjcx_cxDgXscj.html        JSON {items: [...]}
#   考试    kscx_cxXsksxxIndex.html   JSON {items: [...]}
#   消息    index_cxDbsy.html         JSON {items: [...]}，调课/改课提醒都在这里
#   通知    index_cxNews.html 等     HTML 列表；详情 xwck_ckXw.html（HTML）
#   空闲教室 cdjy_cxKxcdlb.html       JSON {items: [...]}，学生会话需传 gnmkdm=N2155
# 注意：正方几乎每个页面都含 csrftoken，判断「掉登录」要看登录表单的 id="yhm"，
# 不能复用课表那边的 _looks_like_login。

_INFO_PATH = BASE_PATH + "/xsxxxggl/xsgrxxwh_cxXsgrxx.html"
_SCORE_PATH = BASE_PATH + "/cjcx/cjcx_cxDgXscj.html"
_EXAM_PATH = BASE_PATH + "/kwgl/kscx_cxXsksxxIndex.html"
_MESSAGE_PATH = BASE_PATH + "/xtgl/index_cxDbsy.html"
_EMPTY_ROOM_PATH = BASE_PATH + "/cdjy/cdjy_cxKxcdlb.html"
_NEWS_PATHS = (
    BASE_PATH + "/xtgl/index_cxNews.html",
    BASE_PATH + "/xtgl/index_cxAreaTwo.html",
)
# 详情地址只接受教务通知模块内的固定页面（可带查询串），避免把任意地址交给已登录的会话去请求
_NOTICE_HREF_RE = re.compile(r"^" + re.escape(BASE_PATH) +
                             r"/xtgl/[A-Za-z0-9_/]*xwck_ckXw\.html(?:\?[A-Za-z0-9_=&%.\-]*)?$")

# 学籍字段白名单：只展示学业身份信息，按此顺序输出。
# 河工大的学籍页实际有 70 多个字段，其中含证件号码、手机号、监护人姓名与电话、
# 家庭住址、高考各科成绩、身高体重等隐私内容，这些一律不读取、不返回。
_PROFILE_ORDER = (
    ("col_xh", "学号"), ("col_xm", "姓名"), ("col_xmpy", "姓名拼音"), ("col_xbm", "性别"),
    ("col_csrq", "出生日期"), ("col_mzm", "民族"), ("col_zzmmm", "政治面貌"), ("col_gj", "国籍/地区"),
    ("col_xslxdm", "学生类型"), ("col_njdm_id", "年级"), ("col_jg_id", "学院"), ("col_zy_id", "专业"),
    ("col_zyfx_id", "专业方向"), ("col_bh_id", "班级"), ("col_rxrq", "入学日期"),
    ("col_jg", "籍贯"), ("col_syd", "生源地"), ("col_xz", "学制"), ("col_xjztdm", "学籍状态"),
    ("col_pyccdm", "培养层次"), ("col_pyfs", "培养方式"), ("col_xslbm", "学生类别"),
)


class _SessionExpired(Exception):
    """登录会话失效（服务端返回了登录页）。"""


def _run(account: str, password: str, work):
    """用缓存的登录会话执行只读查询；会话失效时重新登录再试一次。"""
    if not account:
        raise ValueError("账号不能为空")
    for attempt in (1, 2):
        user = get_user(account, password)
        try:
            return work(user)
        except _SessionExpired:
            if attempt == 2:
                raise RuntimeError("登录已失效，请重新登录后再试")
            invalidate_user(account)
    raise RuntimeError("登录已失效，请重新登录后再试")


def _login_page(text: str) -> bool:
    return 'id="yhm"' in (text or "")


def _json_items(res, what: str) -> list:
    """JSON 接口统一处理：掉登录抛 _SessionExpired，其余异常带状态码与响应片段。"""
    text = res.text or ""
    stripped = text.lstrip()
    if stripped.startswith("{") or stripped.startswith("["):
        try:
            data = res.json()
        except ValueError:
            data = None
        if isinstance(data, dict):
            return data.get("items") or []
    if _login_page(text):
        raise _SessionExpired()
    raise RuntimeError(f"{what}没有返回数据（HTTP {res.status_code}）：{_snippet(text, 100)}")


def _grid_params(**extra) -> dict:
    """正方列表接口的通用分页参数（showCount 取大一些，一次拉完）。"""
    params = {
        "_search": "false",
        "nd": int(time.time() * 1000),
        "queryModel.showCount": "500",
        "queryModel.currentPage": "1",
        "queryModel.sortName": "",
        "queryModel.sortOrder": "asc",
        "time": "0",
    }
    params.update(extra)
    return params


def _clean(value) -> str:
    if value is None:
        return ""
    return re.sub(r"\s+", " ", str(value)).strip()


def _number(value):
    """"92.5" → 92.5；"良好"/空/None → None"""
    text = _clean(value)
    if not text:
        return None
    try:
        return float(text)
    except ValueError:
        return None


_BLOCK_TAGS = {"p", "div", "li", "tr", "h1", "h2", "h3", "h4", "h5", "h6", "table", "blockquote"}


def _drop_element(el, replacement: str) -> None:
    """把节点替换成一段文本，保留它后面的尾随文本。"""
    parent = el.getparent()
    if parent is None:
        return
    text = replacement + (el.tail or "")
    prev = el.getprevious()
    if prev is not None:
        prev.tail = (prev.tail or "") + text
    else:
        parent.text = (parent.text or "") + text
    parent.remove(el)


def _html_text(html: str) -> str:
    """HTML 片段 → 保留段落的纯文本。<br> 记为换行，块级元素之间空一行。

    必须先建 DOM 再在节点上处理：如果提前把闭合标签换成换行，解析器会把相邻的段落并成一段。
    """
    if not (html or "").strip():
        return ""
    root = pq(html)[0]
    for el in list(root.iter("script", "style")):
        for child in list(el):
            el.remove(child)
        el.text = ""
    for br in list(root.iter("br")):
        _drop_element(br, "\n")
    for img in list(root.iter("img")):
        _drop_element(img, "[图片]")
    for el in root.iter():
        if isinstance(el.tag, str) and el.tag.lower() in _BLOCK_TAGS:
            el.tail = "\n\n" + (el.tail or "")  # 段落之间空一行；多层嵌套产生的多余空行后面会合并
    raw = "".join(root.itertext()).replace("\xa0", " ")
    out = []
    for line in raw.split("\n"):
        line = line.strip()
        if line:
            out.append(line)
        elif out and out[-1] != "":
            out.append("")
    return "\n".join(out).strip()


def _parse_exam_time(text):
    """'2026-12-10(16:20-18:20)' → ('2026-12-10', '16:20', '18:20')；无法识别时三个都为空串。"""
    m = re.search(r"(\d{4}-\d{1,2}-\d{1,2})\D+(\d{1,2}:\d{2})\D+(\d{1,2}:\d{2})", text or "")
    if m:
        return m.group(1), m.group(2), m.group(3)
    # 只有日期、没有时间段的情况
    m2 = re.search(r"(\d{4}-\d{1,2}-\d{1,2})", text or "")
    return (m2.group(1), "", "") if m2 else ("", "", "")


def fetch_profile(account: str, password: str) -> str:
    """学籍信息。返回 JSON：{"fields": [[标题, 值], ...]}，只含白名单内的字段，隐私字段不返回。"""

    def work(user):
        res = user.get(_INFO_PATH, params={"gnmkdm": "N100801", "layout": "default", "su": account}, timeout=20)
        text = res.text or ""
        if 'id="col_xh"' not in text:
            if _login_page(text):
                raise _SessionExpired()
            raise RuntimeError(f"学籍信息没有返回数据（HTTP {res.status_code}）：{_snippet(text, 100)}")
        doc = pq(text)
        fields = []
        for cid, fallback in _PROFILE_ORDER:
            col = doc("#" + cid)
            p = col("p.form-control-static") if col else None
            value = _clean(p.text()) if p else ""
            if not value:
                continue
            label = _clean(col.parent().children("label").eq(0).text()).rstrip("：:").strip()
            fields.append([label or fallback, value])
        return json.dumps({"fields": fields, "updated_at": int(time.time() * 1000)}, ensure_ascii=False)

    return _run(account, password, work)



def _score_item(raw: dict) -> dict:
    return {
        "course": _clean(raw.get("kcmc")),
        "code": _clean(raw.get("kch")),
        "nature": _clean(raw.get("kcxzmc")),
        "category": _clean(raw.get("kclbmc")),
        "teacher": _clean(raw.get("jsxm")),
        "class_name": _clean(raw.get("jxbmc")),
        "method": _clean(raw.get("khfsmc")),
        "exam_nature": _clean(raw.get("ksxz")),
        "score": _clean(raw.get("cj")),
        # 数值成绩优先取 cj；cj 是等级（优/良/及格）时再看百分制字段 bfzcj
        "score_numeric": _number(raw.get("cj")) if _number(raw.get("cj")) is not None else _number(raw.get("bfzcj")),
        "credit": _number(raw.get("xf")),
        "point": _number(raw.get("jd")),
        "department": _clean(raw.get("kkbmmc")),
        "note": _clean(raw.get("bzxx")),
        "submitted_at": _clean(raw.get("tjsj")),
    }


def _summary(items: list) -> dict:
    """统计只计入数字成绩的课程；等级制成绩（优/良/及格…）不参与平均分。"""
    scores = [i["score_numeric"] for i in items if i["score_numeric"] is not None]
    credits = [i["credit"] for i in items if i["credit"] is not None]
    weighted, weight = 0.0, 0.0
    for i in items:
        if i["point"] is not None and i["credit"]:
            weighted += i["point"] * i["credit"]
            weight += i["credit"]
    return {
        "count": len(items),
        "credit_total": round(sum(credits), 2),
        "avg_score": round(sum(scores) / len(scores), 2) if scores else None,
        "avg_point": round(weighted / weight, 3) if weight else None,
    }


def fetch_scores(account: str, password: str, year: int, term: int) -> str:
    """成绩。返回 JSON：{"year","term","label","items":[...],"summary":{...}}"""
    year, term = int(year), int(term)
    xqm = TERM_CODE.get(term)
    if xqm is None:
        raise ValueError(f"未知学期: {term}")

    def work(user):
        res = user.post(_SCORE_PATH, params={"doType": "query", "gnmkdm": "N305005", "su": account},
                         data=_grid_params(xnm=year, xqm=xqm), timeout=20)
        items = [_score_item(i) for i in _json_items(res, "成绩")]
        return json.dumps({"year": year, "term": term, "label": f"{year}-{year + 1} 学年 第 {term} 学期",
                           "items": items, "summary": _summary(items),
                           "updated_at": int(time.time() * 1000)}, ensure_ascii=False)

    return _run(account, password, work)



def _exam_item(raw: dict) -> dict:
    date, start, end = _parse_exam_time(raw.get("kssj"))
    teacher = _clean(raw.get("jsxx"))
    teacher = teacher.split("/")[-1] if "/" in teacher else teacher
    return {
        "course": _clean(raw.get("kcmc")),
        "exam_name": _clean(raw.get("ksmc")),
        "date": date,
        "start": start,
        "end": end,
        "time_raw": _clean(raw.get("kssj")),
        "room": _clean(raw.get("cdmc")),
        "campus": _clean(raw.get("cdxqmc")) or _clean(raw.get("xqmc")),
        "seat": _clean(raw.get("zwh")),
        "method": _clean(raw.get("khfs")),
        "teacher": teacher,
        "class_name": _clean(raw.get("jxbmc")),
        "credit": _clean(raw.get("xf")),
        "retake": _clean(raw.get("cxbj")) not in ("", "否"),
        "course_time_raw": _clean(raw.get("sksj")),
    }


def fetch_exams(account: str, password: str, year: int, term: int) -> str:
    """考试安排。返回 JSON：{"year","term","label","items":[...]}，按考试时间升序。"""
    year, term = int(year), int(term)
    xqm = TERM_CODE.get(term)
    if xqm is None:
        raise ValueError(f"未知学期: {term}")

    def work(user):
        res = user.post(_EXAM_PATH, params={"doType": "query", "gnmkdm": "N358105", "su": account},
                        data=_grid_params(xnm=year, xqm=xqm), timeout=20)
        items = [_exam_item(i) for i in _json_items(res, "考试安排")]
        # 已知时间的在前（升序），未定时间的排在最后
        items.sort(key=lambda i: (i["date"] == "", i["date"], i["start"]))
        return json.dumps({"year": year, "term": term, "label": f"{year}-{year + 1} 学年 第 {term} 学期",
                           "items": items, "updated_at": int(time.time() * 1000)}, ensure_ascii=False)

    return _run(account, password, work)



def fetch_messages(account: str, password: str, limit: int = 200) -> str:
    """教务消息（调课/改课提醒等）。返回 JSON：{"items":[{time,title,content,unread}]}"""
    limit = max(1, min(int(limit), 1000))

    def work(user):
        res = user.post(_MESSAGE_PATH, params={"doType": "query", "gnmkdm": "index", "su": account},
                         data=_grid_params(sfyy="0", flag="1", **{"queryModel.showCount": str(limit),
                                                                  "queryModel.sortName": "cjsj",
                                                                  "queryModel.sortOrder": "desc"}), timeout=20)
        items = [{
            "time": _clean(i.get("cjsj")),
            "title": _clean(i.get("xxbt")),
            "content": _clean(i.get("xxnr")),
            "unread": _clean(i.get("clzt")) == "0",
        } for i in _json_items(res, "教务消息")]
        return json.dumps({"items": items, "updated_at": int(time.time() * 1000)}, ensure_ascii=False)

    return _run(account, password, work)



def _notice_tag(text: str) -> str:
    """'【置顶】【通知】标题' → '通知'：置顶/置底是展示状态，不算分类标签。"""
    for m in re.finditer(r"【(.+?)】", text or ""):
        if m.group(1) not in ("置顶", "置底"):
            return m.group(1)
    return ""


def fetch_notices(account: str, password: str) -> str:
    """教务通知列表（首页的「通知」与第二区块）。返回 JSON：{"items":[{title,time,tag,pinned,href}]}"""
    out, seen = [], set()

    def work(user):
        for path in _NEWS_PATHS:
            res = user.get(path, params={"localeKey": "zh_CN", "gnmkdm": "index", "su": account}, timeout=20)
            text = res.text or ""
            if _login_page(text):
                raise _SessionExpired()
            for a in pq(text)("a.list-group-item"):
                a = pq(a)
                href = a.attr("href") or ""
                if not _NOTICE_HREF_RE.match(href) or href in seen:
                    continue
                # 列表项的 span.title 里是「【置顶】【通知】标题」三类内容混排
                raw_title = _clean(a("span.title").text())
                seen.add(href)
                out.append({
                    "title": re.sub(r"【.*?】", "", raw_title).strip() or "(无标题)",
                    "time": _clean(a("span.time").text()),
                    "tag": _notice_tag(raw_title),
                    "pinned": "【置顶】" in raw_title,
                    "href": href,
                })
        return json.dumps({"items": out, "updated_at": int(time.time() * 1000)}, ensure_ascii=False)

    return _run(account, password, work)



def fetch_notice_detail(account: str, password: str, href: str) -> str:
    """通知详情。href 必须是教务通知模块内的 xwck_ckXw 页面。"""
    href = (href or "").strip()
    if not _NOTICE_HREF_RE.match(href):
        raise ValueError("通知地址无效")
    base = href.split("?", 1)[0]

    def work(user):
        # 查询串（xwbh=通知编号）必须原样带回，所以用完整地址请求
        res = user.get(BASE + href, params={"gnmkdm": "index"}, timeout=20)
        text = res.text or ""
        if _login_page(text):
            raise _SessionExpired()
        doc = pq(text)
        heading = doc(".text-center")
        title = _clean(heading.eq(0).text()) if heading else ""
        meta = {}
        for span in doc(".news_title1 span").items():
            kv = _clean(span.text()).split("：", 1)
            if len(kv) == 2:
                meta[kv[0]] = kv[1].strip()
        con = doc(".news_con")
        attachments = []
        page_url = BASE + base  # 相对路径以详情页自身为基准
        for a in con("a").items():
            a = pq(a)
            raw = a.attr("href") or ""
            url = urljoin(page_url, raw.strip())
            host = urlsplit(url).netloc.lower()
            if not url.startswith("http") or not host.endswith(HOST):
                continue  # 只保留学校教务主机上的附件
            attachments.append({"name": _clean(a.text()) or url.rsplit("/", 1)[-1], "url": url})
        return json.dumps({
            "title": title or "(无标题)",
            "publisher": meta.get("发布人", ""),
            "time": meta.get("发布时间", ""),
            "views": meta.get("浏览人数", ""),
            "content": _html_text(con.html() or ""),
            "attachments": attachments,
        }, ensure_ascii=False)

    return _run(account, password, work)



def _int_or_none(value):
    text = _clean(value)
    if not text:
        return None
    try:
        return int(text)
    except ValueError:
        return None


def _empty_room_item(raw: dict) -> dict:
    return {
        "id": _clean(raw.get("cd_id")),
        "code": _clean(raw.get("cdbh")),
        "name": _clean(raw.get("cdmc")),
        "short_name": _clean(raw.get("cdjc")),
        "building_code": _clean(raw.get("lh")),
        "building": _clean(raw.get("jxlmc")),
        "campus_id": _clean(raw.get("xqh_id")),
        "campus": _clean(raw.get("xqmc")),
        "category_id": _clean(raw.get("cdlb_id")),
        "category": _clean(raw.get("cdlbmc")),
        "seats": _int_or_none(raw.get("zws")),
        "borrowable": _clean(raw.get("sfkjy")) == "是",
    }


def fetch_empty_rooms(
    account: str,
    password: str,
    year: int,
    term: int,
    campus_id: str,
    week: int,
    weekday: int,
    sections_mask: int,
) -> str:
    """空闲教室查询。zcd 与 jcd 为正方 1-based 位掩码，一次拉取整校区结果供本地即时筛选。"""
    year, term = int(year), int(term)
    xqm = TERM_CODE.get(term)
    if xqm is None:
        raise ValueError(f"未知学期: {term}")
    week, weekday, sections_mask = int(week), int(weekday), int(sections_mask)
    if not (1 <= week <= 30):
        raise ValueError(f"周次超出范围: {week}")
    if not (1 <= weekday <= 7):
        raise ValueError(f"星期超出范围: {weekday}")
    if sections_mask <= 0:
        raise ValueError("请至少选择一个节次")
    campus_id = _clean(campus_id) or "1"

    def work(user):
        # 河工大单校区场地最多 ~1700 条，showCount=2000 一次取全量；cdjy_cxQtlb 对学生返回错误页，因此不传楼栋/类别而在本地过滤
        res = user.post(
            _EMPTY_ROOM_PATH,
            params={"doType": "query", "gnmkdm": "N2155", "su": account},
            data=_grid_params(
                fwzt="cx",
                xqh_id=campus_id,
                xnm=year,
                xqm=xqm,
                cdlb_id="",
                cdejlb_id="",
                qszws="",
                jszws="",
                cdmc="",
                lh="",
                jyfs="0",
                cdjylx="",
                zcd=str(1 << (week - 1)),
                xqj=str(weekday),
                jcd=str(sections_mask),
                **{
                    "queryModel.showCount": "2000",
                    "queryModel.sortName": "cdbh",
                    "queryModel.sortOrder": "asc",
                },
            ),
            timeout=25,
        )
        items = [_empty_room_item(i) for i in _json_items(res, "空闲教室") if _clean(i.get("cdmc"))]
        return json.dumps(
            {
                "year": year,
                "term": term,
                "campus_id": campus_id,
                "week": week,
                "weekday": weekday,
                "sections_mask": sections_mask,
                "items": items,
                "updated_at": int(time.time() * 1000),
            },
            ensure_ascii=False,
        )

    return _run(account, password, work)


# ---------------------------------------------------------------- 教务自主选课 / 退课 / 抢课

_XK_INDEX_PATH = BASE_PATH + "/xsxk/zzxkyzb_cxZzxkYzbIndex.html?gnmkdm=N253512&layout=default"
_XK_DISPLAY_PATH = BASE_PATH + "/xsxk/zzxkyzb_cxZzxkYzbDisplay.html?gnmkdm=N253512"
_XK_CHOOSED_PATH = BASE_PATH + "/xsxk/zzxkyzb_cxZzxkYzbChoosedDisplay.html?gnmkdm=N253512"
_XK_PART_PATH = BASE_PATH + "/xsxk/zzxkyzb_cxZzxkYzbPartDisplay.html?gnmkdm=N253512"
_XK_PROBE_PATH = BASE_PATH + "/xsxk/zzxkyzbjk_cxJxbWithKchZzxkYzb.html?gnmkdm=N253512"
_XK_SUBMIT_PATH = BASE_PATH + "/xsxk/zzxkyzbjk_xkBcZzxkYzb.html?gnmkdm=N253512"
_XK_DROP_PATH = BASE_PATH + "/xsxk/zzxkyzb_tuikBcZzxkYzb.html?gnmkdm=N253512"

_XK_CLOSED_KEYWORDS = (
    "不在选课", "未到选课", "未开放", "尚未开始", "选课结束", "已结束", "不属于选课",
    "选课时间已过", "暂未开放", "禁止选课",
)


def _xk_extract_context(user, year: int = 0, term: int = 0) -> dict:
    """打开选课主页解析当前轮次隐藏表单参数（xkkz_id/xqh_id/jg_id/zyh_id 等）。"""
    res = user.get(BASE + _XK_INDEX_PATH, timeout=20)
    html = res.text or ""
    if _login_page(html):
        raise _SessionExpired()

    ctx = {}
    for key in (
        "xkkz_id", "xklc", "rwlx", "xkly", "bklx_id", "sfkkjyxdxnxq", "kzkcgs",
        "xqh_id", "jg_id", "zyh_id", "zyfx_id", "njdm_id", "bh_id", "xbm", "xslbdm",
        "ccdm", "xsbj", "sfkknj", "sfkkzy", "sfznkx", "zdkxms", "sfkxq", "sfkcfx",
        "kkbk", "kkbkdj", "sfkgbcx", "sfrxtgkcxd", "tykczgxdcs", "xkxnm", "xkxqm",
        "rlgz", "rlkz", "cdrlkz",
    ):
        val = _extract_input_val(html, key)
        if not val:
            m = re.search(rf'\bid=["\']{re.escape(key)}["\'][^>]*\bvalue=["\']([^"\']*)["\']', html, flags=re.I)
            if m:
                val = m.group(1)
        if val:
            ctx[key] = val

    # Tab 上有时携带不同板块的 xkkz_id，若主表单为空则补全第一颗可见选课标签
    if not ctx.get("xkkz_id"):
        m_tab = re.search(r"queryCourse\([^,]+,\s*['\"]([A-Za-z0-9_]+)['\"]", html)
        if m_tab:
            ctx["xkkz_id"] = m_tab.group(1)

    if year and not ctx.get("xkxnm"):
        ctx["xkxnm"] = str(year)
    if term and TERM_CODE.get(int(term)) and not ctx.get("xkxqm"):
        ctx["xkxqm"] = TERM_CODE[int(term)]

    plain_msg = _clean(pq(html)(".alert-danger, .alert-warning, #tips, .nodata").text())
    if any(k in plain_msg for k in _XK_CLOSED_KEYWORDS):
        ctx["_closed_msg"] = plain_msg
    elif not ctx.get("xkkz_id") and any(k in _clean(pq(html).text()) for k in _XK_CLOSED_KEYWORDS):
        ctx["_closed_msg"] = "当前不在选课时间阶段"
    return ctx


def _xk_parse_list_rows(res, fallback_xkkz: str = "") -> list:
    text = res.text or ""
    if _login_page(text):
        raise _SessionExpired()
    stripped = text.lstrip()
    if not (stripped.startswith("{") or stripped.startswith("[")):
        return []
    root = res.json()
    raw_items = root.get("tmpList") or root.get("items") or root.get("list") or root.get("rows") or []
    out = []
    for o in raw_items:
        if not isinstance(o, dict):
            continue
        jxb = _clean(o.get("jxb_id") or o.get("jxbId") or o.get("jxbxh"))
        name = _clean(o.get("kcmc") or o.get("kcbmc") or o.get("courseName"))
        if not jxb or not name:
            continue
        out.append({
            "jxb_id": jxb,
            "kch_id": _clean(o.get("kch_id") or o.get("kch") or o.get("kchId")),
            "xkkz_id": _clean(o.get("xkkz_id") or o.get("xkkzId")) or fallback_xkkz,
            "name": name,
            "teacher": _clean(o.get("jsxx") or o.get("xm") or o.get("jsxm")),
            "credit": _clean(o.get("xf") or o.get("xfinfo")),
            "selected": _clean(o.get("yxzrs") or o.get("yxrs") or o.get("jxbrs")),
            "capacity": _clean(o.get("jxbrl") or o.get("zrs") or o.get("capacity")),
            "time": _clean(o.get("sksj") or o.get("ypsj") or o.get("sksjms")),
            "place": _clean(o.get("jxdd") or o.get("cdmc") or o.get("jsmc")),
            "state_text": _clean(o.get("sfsq") or o.get("xkzt") or o.get("zt") or o.get("bksd")),
            "do_jxb_id": _clean(o.get("do_jxb_id") or o.get("doJxbId")),
        })
    return out


def fetch_course_selection_list(account: str, password: str, year: int = 0, term: int = 0, keyword: str = "") -> str:
    """获取正方教务可选课程列表；非选课期返回 window_closed=True 与教务原话，避免白刷风控。"""
    kw = _clean(keyword)

    def work(user):
        ctx = _xk_extract_context(user, int(year or 0), int(term or 0))
        closed_msg = ctx.pop("_closed_msg", "")
        if closed_msg:
            return json.dumps({
                "window_closed": True,
                "message": closed_msg,
                "xkkz_id": ctx.get("xkkz_id", ""),
                "items": [],
            }, ensure_ascii=False)

        form = dict(ctx)
        form.update({
            "kzlx": "ck",
            "kspage": "1",
            "jspage": "100",
            "jxbzb": "",
            "queryModel.showCount": "100",
            "queryModel.currentPage": "1",
            "queryModel.sortName": "",
            "queryModel.sortOrder": "asc",
        })
        if kw:
            form["filter_list[0]"] = kw
        res = user.post(BASE + _XK_DISPLAY_PATH, data=form, timeout=20)
        items = _xk_parse_list_rows(res, ctx.get("xkkz_id", ""))
        msg = ""
        if not items:
            try:
                j = res.json()
                msg = _clean(j.get("msg") or j.get("message"))
            except Exception:
                msg = _snippet(res.text or "", 120)
        closed = any(k in msg for k in _XK_CLOSED_KEYWORDS)
        return json.dumps({
            "window_closed": closed,
            "message": msg,
            "xkkz_id": ctx.get("xkkz_id", ""),
            "items": items,
        }, ensure_ascii=False)

    return _run(account, password, work)


def fetch_selected_courses(account: str, password: str, year: int = 0, term: int = 0) -> str:
    """获取正方教务已选课程列表。"""

    def work(user):
        ctx = _xk_extract_context(user, int(year or 0), int(term or 0))
        form = dict(ctx)
        form.pop("_closed_msg", None)
        form.update({
            "queryModel.showCount": "100",
            "queryModel.currentPage": "1",
        })
        res = user.post(BASE + _XK_CHOOSED_PATH, data=form, timeout=20)
        items = _xk_parse_list_rows(res, ctx.get("xkkz_id", ""))
        return json.dumps({"items": items}, ensure_ascii=False)

    return _run(account, password, work)


def _xk_resolve_dynamic_id(user, ctx: dict, jxb_id: str, kch_id: str, xkkz_id: str):
    """每次现取动态加密 do_jxb_id（正方该凭证有时效且不可缓存）。"""
    part_form = dict(ctx)
    part_form.update({
        "jxb_id": jxb_id,
        "kch_id": kch_id,
        "xkkz_id": xkkz_id or ctx.get("xkkz_id", ""),
        "xnm": ctx.get("xkxnm", ""),
        "xqm": ctx.get("xkxqm", ""),
        "queryModel.showCount": "30",
        "queryModel.currentPage": "1",
    })
    res = user.post(BASE + _XK_PART_PATH, data=part_form, timeout=15)
    text = res.text or ""
    if _login_page(text):
        raise _SessionExpired()
    try:
        root = res.json()
    except Exception:
        return "", xkkz_id, "教学班详情返回异常"

    rows = root if isinstance(root, list) else (root.get("items") or root.get("list") or root.get("rows") or [])
    picked = None
    for r in rows:
        if isinstance(r, dict):
            if _clean(r.get("jxb_id") or r.get("jxbId")) == jxb_id or picked is None:
                picked = r
    do_jxb = _clean((picked or {}).get("do_jxb_id") or (picked or {}).get("doJxbId"))
    if not do_jxb and isinstance(root, dict):
        do_jxb = _clean(root.get("do_jxb_id") or root.get("doJxbId") or root.get("jx0404id"))
    resolved_xkkz = _clean((picked or {}).get("xkkz_id") or (picked or {}).get("xkkzId")) or xkkz_id or ctx.get("xkkz_id", "")
    msg = _clean(root.get("msg") or root.get("message")) if isinstance(root, dict) else ""
    return do_jxb, resolved_xkkz, msg


def submit_course_select(account: str, password: str, jxb_id: str, kch_id: str, xkkz_id: str = "", year: int = 0, term: int = 0) -> str:
    """四步流水线选课：主页上下文 → 现取 do_jxb_id → 前置探针 → 提交选课。"""

    def work(user):
        ctx = _xk_extract_context(user, int(year or 0), int(term or 0))
        closed_msg = ctx.pop("_closed_msg", "")
        if closed_msg:
            return json.dumps({"ok": False, "closed": True, "message": closed_msg}, ensure_ascii=False)

        do_jxb, use_xkkz, msg = _xk_resolve_dynamic_id(user, ctx, jxb_id, kch_id, xkkz_id)
        if not do_jxb:
            reason = msg or "未拿到教学班提交凭证，可能尚未到选课时间"
            closed = any(k in reason for k in _XK_CLOSED_KEYWORDS)
            return json.dumps({"ok": False, "closed": closed, "message": reason}, ensure_ascii=False)

        # 前置探针
        probe_res = user.post(
            BASE + _XK_PROBE_PATH,
            data={"jxb_id": jxb_id, "do_jxb_id": do_jxb, "kch_id": kch_id},
            timeout=15,
        )
        if _login_page(probe_res.text or ""):
            raise _SessionExpired()
        try:
            pj = probe_res.json()
            pflag = str(pj.get("flag") if pj.get("flag") is not None else pj.get("success", "")).lower()
            pmsg = _clean(pj.get("msg") or pj.get("message"))
            if pflag not in ("1", "true", ""):
                return json.dumps({
                    "ok": False,
                    "closed": any(k in pmsg for k in _XK_CLOSED_KEYWORDS),
                    "message": pmsg or "教务系统前置校验未通过",
                }, ensure_ascii=False)
        except Exception:
            pass

        # 正式提交
        sub_res = user.post(
            BASE + _XK_SUBMIT_PATH,
            data={
                "jxb_ids": do_jxb,
                "kch_id": kch_id,
                "kch_id2": kch_id,
                "xkkz_id": use_xkkz,
                "jxb_id": jxb_id,
                "txbsfrl": "1",
                "rxkzlx": "1",
                "qz": "0",
            },
            timeout=15,
        )
        if _login_page(sub_res.text or ""):
            raise _SessionExpired()
        try:
            sj = sub_res.json()
            smsg = _clean(sj.get("msg") or sj.get("message"))
            flag_val = str(sj.get("flag") if sj.get("flag") is not None else sj.get("success", "")).lower()
            ok = flag_val in ("1", "true") or ("成功" in smsg and "失败" not in smsg)
            closed = (not ok) and any(k in smsg for k in _XK_CLOSED_KEYWORDS)
            return json.dumps({"ok": ok, "closed": closed, "message": smsg or ("选课成功" if ok else "教务未返回具体原因")}, ensure_ascii=False)
        except Exception:
            return json.dumps({"ok": False, "closed": False, "message": "提交接口未返回 JSON，请到教务网页确认结果"}, ensure_ascii=False)

    return _run(account, password, work)


def submit_course_drop(account: str, password: str, jxb_id: str, kch_id: str, xkkz_id: str = "", do_jxb_id: str = "", year: int = 0, term: int = 0) -> str:
    """退课接口：提交退选并将教务原话返回给用户。"""

    def work(user):
        ctx = _xk_extract_context(user, int(year or 0), int(term or 0))
        ctx.pop("_closed_msg", None)
        use_do = do_jxb_id
        if not use_do:
            use_do, _, _ = _xk_resolve_dynamic_id(user, ctx, jxb_id, kch_id, xkkz_id)
        res = user.post(
            BASE + _XK_DROP_PATH,
            data={
                "jxb_ids": use_do or jxb_id,
                "kch_id": kch_id,
                "jxb_id": jxb_id,
            },
            timeout=15,
        )
        if _login_page(res.text or ""):
            raise _SessionExpired()
        try:
            dj = res.json()
            msg = _clean(dj.get("msg") or dj.get("message"))
            ok = str(dj.get("flag") if dj.get("flag") is not None else dj.get("success", "")).lower() in ("1", "true") or "成功" in msg
            return json.dumps({"ok": ok, "message": msg or ("退课成功" if ok else "退课未确认，请检查已选列表")}, ensure_ascii=False)
        except Exception:
            raw = (res.text or "").strip()
            if raw in ("1", "true") or "成功" in raw:
                return json.dumps({"ok": True, "message": "退课成功"}, ensure_ascii=False)
            return json.dumps({"ok": False, "message": "退课接口返回异常，请刷新已选列表确认"}, ensure_ascii=False)

    return _run(account, password, work)
