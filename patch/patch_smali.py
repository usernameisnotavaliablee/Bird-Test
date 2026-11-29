#!/usr/bin/env python3
"""Idempotent smali hooks for the real 2.6.454 apktool tree.

The qx implementation lives in classes7.dex.  This script only adds tiny
static calls in the existing smali; it does not compile jadx Java output.

Usage:
    patch_smali.py <apktool-tree>
    patch_smali.py --check <apktool-tree>
"""

import os
import re
import sys


DA = "smali_classes3/da/b.smali"
YB = "smali_classes3/yb/f.smali"
BASE = "smali_classes2/com/kingosoft/activity_kb_common/BaseApplication.smali"
Q7_PREFS = "smali_classes2/q7/a.smali"
LOGIN_PAGE = "smali_classes2/com/kingosoft/activity_kb_common/LoginActivity.smali"
LOGOUT = (
    "smali_classes2/com/kingosoft/activity_kb_common/"
    "ui/activity/settings/SetActivity$k.smali"
)
STARTUP_PAYLOADS = (
    (
        "smali_classes2/com/kingosoft/activity_kb_common/LogoImageActivity$a.smali",
        "public callback(Ljava/lang/String;)V",
    ),
    (
        "smali_classes2/com/kingosoft/activity_kb_common/LogoImageActivity$b.smali",
        "public callback(Ljava/lang/String;)V",
    ),
    (
        "smali_classes2/com/kingosoft/activity_kb_common/LogoImageActivity$p.smali",
        "public callback(Ljava/lang/String;)V",
    ),
    (
        "smali_classes2/com/kingosoft/activity_kb_common/LogoImageActivity$l.smali",
        "public e(Ljava/lang/Object;I)V",
    ),
    (
        "smali_classes2/com/kingosoft/activity_kb_common/ui/activity/frame/Main$s.smali",
        "public e(Ljava/lang/Object;I)V",
    ),
    (
        "smali_classes2/com/kingosoft/activity_kb_common/ui/activity/frame/Main$t.smali",
        "public callback(Ljava/lang/String;)V",
    ),
    (
        "smali_classes2/com/kingosoft/activity_kb_common/ui/activity/frame/Main$u.smali",
        "public callback(Ljava/lang/String;)V",
    ),
)
STARTUP_ERRORS = (
    (
        "smali_classes2/com/kingosoft/activity_kb_common/LogoImageActivity$b.smali",
        "public callbackError(Ljava/lang/Exception;)V",
        "p0",
        "a",
    ),
    (
        "smali_classes2/com/kingosoft/activity_kb_common/LogoImageActivity$a.smali",
        "public callbackError(Ljava/lang/Exception;)V",
        "p0",
        "c",
    ),
    (
        "smali_classes2/com/kingosoft/activity_kb_common/LogoImageActivity$p.smali",
        "public callbackError(Ljava/lang/Exception;)V",
        "p0",
        "a",
    ),
    (
        "smali_classes2/com/kingosoft/activity_kb_common/LogoImageActivity$l.smali",
        "public d(Lokhttp3/Call;Ljava/lang/Exception;I)V",
        "p0",
        "b",
    ),
    (
        "smali_classes2/com/kingosoft/activity_kb_common/ui/activity/frame/Main$s.smali",
        "public d(Lokhttp3/Call;Ljava/lang/Exception;I)V",
        "p0",
        "b",
    ),
    (
        "smali_classes2/com/kingosoft/activity_kb_common/ui/activity/frame/Main$t.smali",
        "public callbackError(Ljava/lang/Exception;)V",
        "p0",
        "a",
    ),
    (
        "smali_classes2/com/kingosoft/activity_kb_common/ui/activity/frame/Main$u.smali",
        "public callbackError(Ljava/lang/Exception;)V",
        "p0",
        "a",
    ),
)


def read(path):
    with open(path, encoding="utf-8") as stream:
        return stream.read()


def write(path, text):
    with open(path, "w", encoding="utf-8") as stream:
        stream.write(text)


def method_block(text, signature):
    start = text.find(".method " + signature + "\n")
    if start < 0:
        raise SystemExit("missing method: " + signature)
    end = text.find(".end method", start)
    if end < 0:
        raise SystemExit("unterminated method: " + signature)
    return start, end + len(".end method\n")


def replace_method(text, signature, body):
    start, end = method_block(text, signature)
    return text[:start] + body + text[end:]


def insert_after_locals(text, signature, snippet, marker):
    if marker in text:
        return text, False
    start, end = method_block(text, signature)
    block = text[start:end]
    match = re.search(r"^    \.locals\s+\d+\n", block, re.M)
    if not match:
        raise SystemExit("missing .locals in " + signature)
    at = start + match.end()
    # Method annotations belong between the method signature and .locals.
    # Some apktool versions preserve a stray annotation after .locals; keep
    # the hook after the complete annotation block in either case.
    rest = block[match.end():]
    annotation = re.search(r"(?:^|\n)    \.annotation\b.*?\n    \.end annotation\n", rest, re.S)
    if annotation and not rest[:annotation.start()].strip():
        at += annotation.end()
    return text[:at] + snippet + text[at:], True


def insert_before_method_return(text, signature, snippet, marker):
    if marker in text:
        return text, False
    start, end = method_block(text, signature)
    block = text[start:end]
    at = block.rfind("    return-void\n")
    if at < 0:
        raise SystemExit("missing return-void in " + signature)
    block = block[:at] + snippet + block[at:]
    return text[:start] + block + text[end:], True


def insert_before(text, anchor, snippet, marker):
    if marker in text:
        return text, False
    count = text.count(anchor)
    if count != 1:
        raise SystemExit("anchor count %d for %r" % (count, anchor))
    return text.replace(anchor, snippet + anchor, 1), True


def insert_after(text, anchor, snippet, marker):
    if marker in text:
        return text, False
    count = text.count(anchor)
    if count != 1:
        raise SystemExit("anchor count %d for %r" % (count, anchor))
    return text.replace(anchor, anchor + snippet, 1), True


def replace_once(text, old, new, marker):
    if marker in text:
        return text, False
    count = text.count(old)
    if count != 1:
        raise SystemExit("replace anchor count %d for %r" % (count, old))
    return text.replace(old, new, 1), True


def replace_in_method(text, signature, old, new, marker):
    start, end = method_block(text, signature)
    block = text[start:end]
    if marker in block:
        return text, False
    count = block.count(old)
    if count != 1:
        raise SystemExit("method replace count %d in %s" % (count, signature))
    return text[:start] + block.replace(old, new, 1) + text[end:], True


def patch_da(tree):
    path = os.path.join(tree, DA)
    text = read(path)

    text, record = insert_after_locals(
        text,
        "public y(Ljava/util/Map;)V",
        "\n    invoke-static {p0, p1}, "
        "Lqx/TimetableHooks;->recordOwnInput(Lda/b;Ljava/util/Map;)V\n",
        "TimetableHooks;->recordOwnInput",
    )

    text, wrap = insert_after_locals(
        text,
        "public v(Lda/b$f;)V",
        "\n    invoke-static {p0, p1}, "
        "Lqx/TimetableHooks;->wrapCallback(Lda/b;Lda/b$f;)Lda/b$f;\n"
        "    move-result-object p1\n",
        "TimetableHooks;->wrapCallback",
    )

    text, login = insert_after_locals(
        text,
        "public n(Landroid/content/Context;Ljava/lang/String;Lda/b$e;)Ljava/lang/String;",
        "\n"
        "    iget-object v2, p0, Lda/b;->r:Lda/b$f;\n"
        "    move-object/from16 v1, p1\n"
        "    move-object v0, p0\n"
        "    invoke-static {v0, v1, v2}, "
        "Lqx/TimetableHooks;->tryCachedVersion("
        "Lda/b;Landroid/content/Context;Lda/b$f;)Z\n"
        "    move-result v0\n"
        "    if-eqz v0, :qx_version_cache_miss\n"
        "    const-string v0, \"\"\n"
        "    return-object v0\n"
        "    :qx_version_cache_miss\n"
        "    iget-object v2, p0, Lda/b;->l:Ljava/util/Map;\n"
        "    iget-object v3, p0, Lda/b;->r:Lda/b$f;\n"
        "    move-object/from16 v1, p1\n"
        "    move-object/from16 v4, p2\n"
        "    move-object/from16 v5, p3\n"
        "    move-object v0, p0\n"
        "    invoke-static/range {v0 .. v5}, "
        "Lqx/TimetableHooks;->tryCachedTimetable("
        "Lda/b;Landroid/content/Context;Ljava/util/Map;Lda/b$f;"
        "Ljava/lang/String;Lda/b$e;)Z\n"
        "    move-result v0\n"
        "    if-eqz v0, :qx_timetable_cache_miss\n"
        "    const-string v0, \"\"\n"
        "    return-object v0\n"
        "    :qx_timetable_cache_miss\n"
        "    move-object v0, p0\n"
        "    invoke-static {v0, v1, v2, v3}, "
        "Lqx/TimetableHooks;->tryCachedLogin("
        "Lda/b;Landroid/content/Context;Ljava/util/Map;Lda/b$f;)Z\n"
        "    move-result v0\n"
        "    if-eqz v0, :qx_login_cache_miss\n"
        "    const-string v0, \"\"\n"
        "    return-object v0\n"
        "    :qx_login_cache_miss\n",
        "TimetableHooks;->tryCachedVersion",
    )

    text, cache = insert_after(
        text,
        "    .line 15\n"
        "    :goto_1\n"
        "    new-instance v0, Lda/b$b;\n",
        "\n"
        "    invoke-static {p0, p1, v11}, "
        "Lqx/TimetableHooks;->deliverAcacheHit("
        "Lda/b;Landroid/content/Context;Ljava/lang/String;)Z\n"
        "    move-result v12\n"
        "    if-eqz v12, :cond_qx_keep_cached_timer\n"
        "    const-string v0, \"0\"\n"
        "    goto :cond_4\n"
        "    :cond_qx_keep_cached_timer\n",
        "TimetableHooks;->deliverAcacheHit",
    )

    text, silent_cache = replace_in_method(
        text,
        "public o(Landroid/content/Context;Ljava/lang/String;Lda/b$e;Ljava/lang/Boolean;)Ljava/lang/String;",
        "    invoke-virtual {v6, v5}, Lt9/a;->f(Ljava/lang/String;)Ljava/lang/String;\n"
        "\n"
        "    move-result-object v11\n",
        "    invoke-static {v10}, Lqx/TimetableHooks;->isSilent(Lda/b;)Z\n"
        "    move-result v0\n"
        "    if-eqz v0, :qx_acache_read\n"
        "    const/4 v11, 0x0\n"
        "    goto :qx_acache_done\n"
        "    :qx_acache_read\n"
        "    invoke-virtual {v6, v5}, Lt9/a;->f(Ljava/lang/String;)Ljava/lang/String;\n"
        "\n"
        "    move-result-object v11\n"
        "    :qx_acache_done\n",
        "TimetableHooks;->isSilent(Lda/b;)Z",
    )

    write(path, text)
    return record, wrap, login, cache, silent_cache


def patch_version(tree):
    path = os.path.join(tree, YB)
    text = read(path)
    text, changed = insert_after_locals(
        text,
        "public b(Lxb/b;)V",
        "\n"
        "    invoke-static {p0, p1}, "
        "Lqx/TimetableHooks;->interceptVersionCheck(Lyb/f;Lxb/b;)Z\n"
        "    move-result v0\n"
        "    if-eqz v0, :qx_version_continue\n"
        "    return-void\n"
        "    :qx_version_continue\n",
        "TimetableHooks;->interceptVersionCheck",
    )
    write(path, text)
    return changed


def patch_base(tree):
    path = os.path.join(tree, BASE)
    text = read(path)
    text, ready = insert_after(
        text,
        "    sput-object p0, Lcom/kingosoft/activity_kb_common/BaseApplication;->r:Lcom/kingosoft/activity_kb_common/BaseApplication;\n",
        "\n    invoke-static {p0}, "
        "Lqx/TimetableHooks;->onBaseApplicationReady(Landroid/content/Context;)V\n",
        "TimetableHooks;->onBaseApplicationReady",
    )
    text, clear = insert_after_locals(
        text,
        "public C()V",
        "\n"
        "    invoke-static {}, Lqx/TimetableHooks;->shouldAllowSessionWipe()Z\n"
        "    move-result v0\n"
        "    if-nez v0, :qx_allow_wipe_c\n"
        "    return-void\n"
        "    :qx_allow_wipe_c\n",
        "TimetableHooks;->shouldAllowSessionWipe()Z",
    )
    text, force = insert_after_locals(
        text,
        "public F(Landroid/content/Context;Lda/b$h;Z)V",
        "\n"
        "    invoke-static {p1, p3}, "
        "Lqx/TimetableHooks;->shouldAllowSessionWipe(Landroid/content/Context;Z)Z\n"
        "    move-result v0\n"
        "    if-nez v0, :qx_allow_wipe_f\n"
        "    return-void\n"
        "    :qx_allow_wipe_f\n",
        "TimetableHooks;->shouldAllowSessionWipe(Landroid/content/Context;Z)Z",
    )
    write(path, text)
    return ready, clear, force


def patch_logout(tree):
    path = os.path.join(tree, LOGOUT)
    text = read(path)
    anchor = "    invoke-interface {p1}, Landroid/content/DialogInterface;->cancel()V\n"
    snippet = (
        "\n"
        + "    iget-object v0, p0, "
          "Lcom/kingosoft/activity_kb_common/ui/activity/settings/SetActivity$k;->"
          "a:Lcom/kingosoft/activity_kb_common/ui/activity/settings/SetActivity;\n"
        + "    invoke-static {v0}, "
          "Lcom/kingosoft/activity_kb_common/ui/activity/settings/SetActivity;->"
          "K0(Lcom/kingosoft/activity_kb_common/ui/activity/settings/SetActivity;)"
          "Landroid/content/Context;\n"
        + "    move-result-object v0\n"
        + "    invoke-static {v0}, "
          "Lqx/TimetableHooks;->onExplicitLogout(Landroid/content/Context;)V\n"
    )
    text, changed = insert_after(
        text,
        anchor,
        snippet,
        "TimetableHooks;->onExplicitLogout",
    )
    write(path, text)
    return changed


def patch_q7_preferences(tree):
    path = os.path.join(tree, Q7_PREFS)
    text = read(path)
    snippet = (
        "\n"
        "    invoke-static {p1}, "
        "Lqx/TimetableHooks;->shouldBlockLoginCacheWrite(Ljava/lang/String;)Z\n"
        "    move-result v0\n"
        "    if-nez v0, :qx_allow_login_cache_write\n"
        "    return-void\n"
        "    :qx_allow_login_cache_write\n"
    )
    text, changed = insert_after_locals(
        text,
        "public P0(Ljava/lang/String;)V",
        snippet,
        "TimetableHooks;->shouldBlockLoginCacheWrite",
    )
    write(path, text)
    return changed


def startup_payload_context(relative):
    if relative.endswith("LogoImageActivity$a.smali"):
        return (
            "    iget-object v0, p0, "
            "Lcom/kingosoft/activity_kb_common/LogoImageActivity$a;->c:"
            "Lcom/kingosoft/activity_kb_common/LogoImageActivity;\n"
        )
    if relative.endswith("LogoImageActivity$b.smali"):
        return (
            "    iget-object v0, p0, "
            "Lcom/kingosoft/activity_kb_common/LogoImageActivity$b;->a:"
            "Landroid/content/Context;\n"
        )
    if relative.endswith("LogoImageActivity$p.smali"):
        return (
            "    iget-object v0, p0, "
            "Lcom/kingosoft/activity_kb_common/LogoImageActivity$p;->a:"
            "Lcom/kingosoft/activity_kb_common/LogoImageActivity;\n"
        )
    if relative.endswith("LogoImageActivity$l.smali"):
        return (
            "    iget-object v0, p0, "
            "Lcom/kingosoft/activity_kb_common/LogoImageActivity$l;->b:"
            "Lcom/kingosoft/activity_kb_common/LogoImageActivity;\n"
        )
    if relative.endswith("Main$s.smali"):
        return (
            "    iget-object v0, p0, "
            "Lcom/kingosoft/activity_kb_common/ui/activity/frame/Main$s;->b:"
            "Lcom/kingosoft/activity_kb_common/ui/activity/frame/Main;\n"
        )
    if relative.endswith("Main$t.smali"):
        return (
            "    iget-object v0, p0, "
            "Lcom/kingosoft/activity_kb_common/ui/activity/frame/Main$t;->a:"
            "Landroid/content/Context;\n"
        )
    if relative.endswith("Main$u.smali"):
        return (
            "    iget-object v0, p0, "
            "Lcom/kingosoft/activity_kb_common/ui/activity/frame/Main$u;->a:"
            "Lcom/kingosoft/activity_kb_common/ui/activity/frame/Main;\n"
        )
    raise SystemExit("missing startup context: " + relative)


def patch_startup_payloads(tree):
    changed = 0
    for relative, signature in STARTUP_PAYLOADS:
        path = os.path.join(tree, relative)
        text = read(path)
        snippet = (
            "\n"
            "    # qx startup payload guard\n"
            + startup_payload_context(relative)
            + "    invoke-static {v0}, "
              "Lqx/TimetableHooks;->handleStartupError(Landroid/content/Context;)Z\n"
            + "    move-result v0\n"
            + "    if-eqz v0, :qx_startup_payload_continue\n"
            + "    return-void\n"
            + "    :qx_startup_payload_continue\n"
        )
        text, did = insert_after_locals(
            text,
            signature,
            snippet,
            "qx startup payload guard",
        )
        if did:
            write(path, text)
            changed += 1
    return changed


def patch_cached_startup_kick(tree):
    path = os.path.join(
        tree,
        "smali_classes2/com/kingosoft/activity_kb_common/LogoImageActivity$l.smali",
    )
    text = read(path)
    snippet = (
        "\n"
        "    invoke-static {p1}, "
        "Lqx/TimetableHooks;->kickCachedStartup(Landroid/content/Context;)V\n"
    )
    text, changed = insert_before_method_return(
        text,
        "constructor <init>(Lcom/kingosoft/activity_kb_common/LogoImageActivity;)V",
        snippet,
        "TimetableHooks;->kickCachedStartup",
    )
    write(path, text)
    return changed


def patch_login_recovery(tree):
    path = os.path.join(tree, LOGIN_PAGE)
    text = read(path)
    snippet = (
        "\n"
        "    invoke-static {p0}, "
        "Lqx/TimetableHooks;->recoverLoginToMain(Landroid/content/Context;)Z\n"
    )
    text, changed = insert_before_method_return(
        text,
        "public constructor <init>()V",
        snippet,
        "TimetableHooks;->recoverLoginToMain",
    )
    write(path, text)
    return changed


def patch_startup_errors(tree):
    changed = 0
    for relative, signature, holder, field in STARTUP_ERRORS:
        path = os.path.join(tree, relative)
        text = read(path)
        class_name = relative.rsplit("/", 1)[-1][:-6]
        snippet = (
            "\n"
            "    iget-object v0, %s, L%s;->%s:Ljava/lang/Object;\n"
            % (holder, class_name, field)
        )
        # The synthetic fields have concrete types.  Replace this placeholder
        # below by using a p-register directly where the holder is already a Context.
        if field == "a" and class_name.endswith("LogoImageActivity$b"):
            snippet = (
                "\n"
                "    iget-object v0, p0, Lcom/kingosoft/activity_kb_common/LogoImageActivity$b;"
                "->a:Landroid/content/Context;\n"
                "    invoke-static {v0}, "
                "Lqx/TimetableHooks;->handleStartupError(Landroid/content/Context;)Z\n"
                "    move-result v0\n"
                "    if-eqz v0, :qx_startup_continue\n"
                "    return-void\n"
                "    :qx_startup_continue\n"
            )
        elif field == "c" and class_name.endswith("LogoImageActivity$a"):
            snippet = (
                "\n"
                "    iget-object v0, p0, Lcom/kingosoft/activity_kb_common/LogoImageActivity$a;"
                "->c:Lcom/kingosoft/activity_kb_common/LogoImageActivity;\n"
                "    invoke-static {v0}, "
                "Lqx/TimetableHooks;->handleStartupError(Landroid/content/Context;)Z\n"
                "    move-result v0\n"
                "    if-eqz v0, :qx_startup_continue\n"
                "    return-void\n"
                "    :qx_startup_continue\n"
            )
        elif field == "a" and class_name.endswith("LogoImageActivity$p"):
            snippet = (
                "\n"
                "    iget-object v0, p0, Lcom/kingosoft/activity_kb_common/LogoImageActivity$p;"
                "->a:Lcom/kingosoft/activity_kb_common/LogoImageActivity;\n"
                "    invoke-static {v0}, "
                "Lqx/TimetableHooks;->handleStartupError(Landroid/content/Context;)Z\n"
                "    move-result v0\n"
                "    if-eqz v0, :qx_startup_continue\n"
                "    return-void\n"
                "    :qx_startup_continue\n"
            )
        elif field == "b" and class_name.endswith("LogoImageActivity$l"):
            snippet = (
                "\n"
                "    iget-object v0, p0, Lcom/kingosoft/activity_kb_common/LogoImageActivity$l;"
                "->b:Lcom/kingosoft/activity_kb_common/LogoImageActivity;\n"
                "    invoke-static {v0}, "
                "Lqx/TimetableHooks;->handleStartupError(Landroid/content/Context;)Z\n"
                "    move-result v0\n"
                "    if-eqz v0, :qx_startup_continue\n"
                "    return-void\n"
                "    :qx_startup_continue\n"
            )
        elif field == "b" and class_name.endswith("Main$s"):
            snippet = (
                "\n"
                "    iget-object v0, p0, Lcom/kingosoft/activity_kb_common/ui/activity/frame/Main$s;"
                "->b:Lcom/kingosoft/activity_kb_common/ui/activity/frame/Main;\n"
                "    invoke-static {v0}, "
                "Lqx/TimetableHooks;->handleStartupError(Landroid/content/Context;)Z\n"
                "    move-result v0\n"
                "    if-eqz v0, :qx_startup_continue\n"
                "    return-void\n"
                "    :qx_startup_continue\n"
            )
        elif field == "a" and class_name.endswith("Main$t"):
            snippet = (
                "\n"
                "    iget-object v0, p0, Lcom/kingosoft/activity_kb_common/ui/activity/frame/Main$t;"
                "->a:Landroid/content/Context;\n"
                "    invoke-static {v0}, "
                "Lqx/TimetableHooks;->handleStartupError(Landroid/content/Context;)Z\n"
                "    move-result v0\n"
                "    if-eqz v0, :qx_startup_continue\n"
                "    return-void\n"
                "    :qx_startup_continue\n"
            )
        elif field == "a" and class_name.endswith("Main$u"):
            snippet = (
                "\n"
                "    iget-object v0, p0, Lcom/kingosoft/activity_kb_common/ui/activity/frame/Main$u;"
                "->a:Lcom/kingosoft/activity_kb_common/ui/activity/frame/Main;\n"
                "    invoke-static {v0}, "
                "Lqx/TimetableHooks;->handleStartupError(Landroid/content/Context;)Z\n"
                "    move-result v0\n"
                "    if-eqz v0, :qx_startup_continue\n"
                "    return-void\n"
                "    :qx_startup_continue\n"
            )
        else:
            raise SystemExit("unhandled startup hook: " + relative)
        snippet = "\n    # qx startup error guard\n" + snippet.lstrip("\n")
        text, did = insert_after_locals(
            text,
            signature,
            snippet,
            "qx startup error guard",
        )
        if did:
            write(path, text)
            changed += 1
    return changed


def check(tree):
    checks = {
        DA: (
            "TimetableHooks;->recordOwnInput",
            "TimetableHooks;->wrapCallback",
            "TimetableHooks;->tryCachedVersion",
            "TimetableHooks;->tryCachedTimetable",
            "TimetableHooks;->tryCachedLogin",
            "TimetableHooks;->deliverAcacheHit",
            "TimetableHooks;->isSilent(Lda/b;)Z",
        ),
        YB: ("TimetableHooks;->interceptVersionCheck",),
        BASE: (
            "TimetableHooks;->onBaseApplicationReady",
            "TimetableHooks;->shouldAllowSessionWipe()Z",
            "TimetableHooks;->shouldAllowSessionWipe(Landroid/content/Context;Z)Z",
        ),
        Q7_PREFS: ("TimetableHooks;->shouldBlockLoginCacheWrite",),
        LOGIN_PAGE: ("TimetableHooks;->recoverLoginToMain",),
        LOGOUT: ("TimetableHooks;->onExplicitLogout",),
    }
    for relative, _, _, _ in STARTUP_ERRORS:
        checks[relative] = tuple(dict.fromkeys(
            checks.get(relative, ()) + (
                "qx startup error guard",
                "TimetableHooks;->handleStartupError",
            )
        ))
    for relative, _ in STARTUP_PAYLOADS:
        checks[relative] = tuple(dict.fromkeys(
            checks.get(relative, ()) + ("qx startup payload guard",)
        ))
    logo_callback = (
        "smali_classes2/com/kingosoft/activity_kb_common/LogoImageActivity$l.smali"
    )
    checks[logo_callback] = tuple(dict.fromkeys(
        checks[logo_callback] + ("TimetableHooks;->kickCachedStartup",)
    ))
    ok = True
    for relative, markers in checks.items():
        path = os.path.join(tree, relative)
        try:
            text = read(path)
        except OSError as exc:
            print("INVALID %s: %s" % (relative, exc))
            ok = False
            continue
        missing = [marker for marker in markers if marker not in text]
        if missing:
            print("INVALID %s: missing %s" % (relative, ", ".join(missing)))
            ok = False
        else:
            print("OK %s" % relative)
    return 0 if ok else 1


def main(argv):
    args = [arg for arg in argv[1:] if arg != "--check"]
    checking = len(args) != len(argv) - 1
    if len(args) != 1:
        raise SystemExit(__doc__)
    tree = args[0].rstrip("/")
    if not os.path.isdir(tree):
        raise SystemExit("not an apktool tree: " + tree)
    if checking:
        return check(tree)

    da = patch_da(tree)
    version = patch_version(tree)
    base = patch_base(tree)
    q7_prefs = patch_q7_preferences(tree)
    logout = patch_logout(tree)
    startup_payloads = patch_startup_payloads(tree)
    startup_kick = patch_cached_startup_kick(tree)
    login_recovery = patch_login_recovery(tree)
    startup = patch_startup_errors(tree)
    print("da.b: record=%s wrap=%s login=%s acache=%s silent_cache=%s" % da)
    print("yb.f: version=%s" % version)
    print("BaseApplication: hydrate=%s clear_guard=%s forced_login_guard=%s" % base)
    print("q7.a: login cache write guard=%s" % q7_prefs)
    print("SetActivity$k: logout=%s" % logout)
    print("startup cached payload guards=%s" % startup_payloads)
    print("startup cached kick=%s" % startup_kick)
    print("LoginActivity cached recovery=%s" % login_recovery)
    print("startup error guards=%s" % startup)
    return check(tree)


if __name__ == "__main__":
    sys.exit(main(sys.argv))
