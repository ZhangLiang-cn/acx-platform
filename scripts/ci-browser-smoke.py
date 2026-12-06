"""Browser smoke test for the production image, using only a disposable CI instance."""
import os
from pathlib import Path
from playwright.sync_api import sync_playwright, expect

def main():
    if os.environ.get("GITHUB_ACTIONS") != "true":
        raise RuntimeError("This fixture is restricted to CI")
    base = os.environ["ACX_SMOKE_BASE"]
    if base != "http://127.0.0.1:18790":
        raise RuntimeError("Refusing to test a non-fixture target")
    key = os.environ["ACX_SMOKE_ADMIN_KEY"]
    output = Path("browser-diagnostics")
    output.mkdir(exist_ok=True)
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch()
        context = browser.new_context(viewport={"width": 1440, "height": 900})
        page = context.new_page()
        page.set_default_timeout(30000)
        page_errors = []
        page.on("pageerror", lambda error: page_errors.append(str(error)))
        try:
            page.goto(base, wait_until="domcontentloaded")
            login = page.get_by_role("heading", name="连接你的 ACX 实例")
            expect(login).to_be_visible()
            password = page.get_by_placeholder("ACX_ADMIN_KEY")
            connect = page.get_by_role("button", name="连接平台", exact=True)
            expect(connect).to_be_disabled()
            password.fill("invalid-ci-key-" + "x" * 32)
            with page.expect_response(lambda response: response.url.endswith("/api/v1/models")) as rejection:
                connect.click()
            assert rejection.value.status == 401
            expect(page.get_by_role("alert")).to_be_visible()
            expect(login).to_be_visible()
            password.fill(key)
            connect.click()
            expect(page.get_by_role("heading", name="智能工作台", exact=True)).to_be_visible(timeout=90000)
            expect(page.get_by_role("heading", name="让模型更可靠、更专业、更懂业务")).to_be_visible()
            expect(page.get_by_role("button", name="接入模型", exact=True)).to_be_visible()
            expect(page.get_by_role("button", name="发送消息", exact=True)).to_be_disabled()
            expect(page.get_by_role("combobox", name="增强模式")).to_be_visible()
            expect(page.get_by_role("button", name="转为任务", exact=True)).to_have_count(0)

            appearance = page.get_by_role("combobox", name="界面主题")
            appearance.click()
            page.get_by_role("option", name="深色", exact=True).click()
            expect(page.locator("html")).to_have_attribute("data-appearance", "dark")
            assert page.locator("html").evaluate("(el) => getComputedStyle(el).colorScheme") == "dark"
            appearance.click()
            page.get_by_role("option", name="浅色", exact=True).click()
            page.emulate_media(color_scheme="dark")
            assert page.locator("html").evaluate("(el) => getComputedStyle(el).colorScheme") == "light"
            appearance.click()
            page.get_by_role("option", name="跟随系统", exact=True).click()
            assert page.locator("html").evaluate("(el) => getComputedStyle(el).colorScheme") == "dark"
            page.emulate_media(color_scheme="light")
            with page.expect_file_chooser() as chooser:
                page.get_by_role("button", name="上传文件", exact=True).click()
            chooser.value.set_files({"name": "notes.txt", "mimeType": "text/plain", "buffer": "待审阅正文".encode()})
            expect(page.locator("#acx-prompt")).to_have_value("文件正文：notes.txt\n待审阅正文")
            expect(page.get_by_text("文件正文已加入输入框。确认后发送，不会自动上传或保存。")).to_be_visible()
            page.locator("#acx-prompt").fill("")
            page.set_viewport_size({"width": 390, "height": 844})
            assert page.evaluate("document.documentElement.scrollWidth <= document.documentElement.clientWidth + 1")
            page.set_viewport_size({"width": 1440, "height": 960})

            # This fixture intentionally has no generation model configured.
            seeded = page.request.post(base + "/api/v1/context", headers={"X-ACX-Key": key}, data={
                "kind": "KNOWLEDGE", "title": "Kestrel 采购审批规则", "source": "CI evidence fixture",
                "content": "Kestrel 项目的采购审批期限为 27 天。"
            })
            assert seeded.ok
            knowledge = page.get_by_role("button", name="知识库", exact=True)
            knowledge.click()
            expect(page.get_by_role("checkbox", name="仅按可核对的资料回答")).to_be_checked()
            consent = page.get_by_role("checkbox", name="确认本次使用所选资料（普通模式可能发送给模型供应商）")
            send = page.get_by_role("button", name="发送消息", exact=True)
            for prompt, outcome in [
                ("Kestrel 项目的采购审批期限是多少？", "SUPPORTED_EXACT"),
                ("Juniper 项目的采购审批期限是多少？", "INSUFFICIENT_EVIDENCE"),
            ]:
                page.locator("#acx-prompt").fill(prompt)
                expect(send).to_be_disabled()
                consent.check()
                expect(send).to_be_enabled()
                with page.expect_response(lambda response: response.url.endswith("/api/v1/acx/chat")) as evidence_event:
                    send.click()
                report = evidence_event.value.json()
                assert evidence_event.value.ok and report["evidenceStatus"] == outcome and report["calls"] == 0
                if outcome == "SUPPORTED_EXACT":
                    assert report["content"] == "27天" and report["references"][0]["id"] == seeded.json()["id"]
                    expect(page.get_by_text("字段已核对", exact=True)).to_be_visible()
                else:
                    assert report.get("references", []) == []
                    expect(page.get_by_text("证据不足", exact=True)).to_be_visible()
            page.get_by_role("button", name="新建对话", exact=True).click()
            knowledge.click()
            page.screenshot(path=str(output / "chat-workbench.png"), full_page=True)
            nav = page.get_by_role("complementary", name="工作空间导航")
            nav.get_by_role("button", name="工作台", exact=True).click()
            expect(page.get_by_role("heading", name="开始你的工作", exact=True)).to_be_visible()
            page.screenshot(path=str(output / "design-dashboard.png"), full_page=True)
            nav.get_by_role("button", name="认知增强", exact=True).last.click()
            expect(page.get_by_role("heading", name="认知能力体系", exact=True)).to_be_visible()
            for label in ["自我认知","目标管理","思维调度","元认知","自主反思","记忆演化","经验复用","自主学习","幻觉治理","资源优化"]:
                page.get_by_role("navigation", name="功能分类").get_by_role("button", name=label, exact=True).click()
                expect(page.get_by_role("region", name="功能详情").get_by_role("heading", name=label, exact=True)).to_be_visible()
            page.screenshot(path=str(output / "design-cognitive.png"), full_page=True)
            for label, heading in [("专家中心","专家目录"),("连接器","远程工具连接"),("推理资源","模型资源池"),("系统设置","平台配置")]:
                nav.get_by_role("button", name=label, exact=True).click()
                expect(page.get_by_role("region", name="功能详情").get_by_role("heading", name=heading, exact=True)).to_be_visible()
            page.screenshot(path=str(output / "design-settings.png"), full_page=True)
            nav.get_by_role("button", name="智能对话", exact=True).click()
            expect(page.get_by_role("heading", name="智能工作台", exact=True)).to_be_visible()

            page.get_by_role("complementary", name="工作空间导航").get_by_role("button", name="能力对照", exact=True).click()
            expect(page.get_by_role("heading", name="同一个模型，两种运行方式")).to_be_visible()
            expect(page.get_by_role("button", name="运行能力对照", exact=True)).to_be_disabled()
            page.get_by_role("combobox", name="输出上限").click()
            expect(page.get_by_role("listbox", name="输出上限")).to_be_visible()
            page.get_by_role("option", name="256 词元").click()
            expect(page.get_by_role("listbox", name="输出上限")).to_have_count(0)
            expect(page.get_by_role("combobox", name="参考模型")).to_be_visible()
            expect(page.get_by_role("checkbox", name="反思增强", exact=False)).to_be_visible()
            page.screenshot(path=str(output / "capability-comparison.png"), full_page=True)
            page.get_by_role("button", name="运行概览", exact=True).click()
            expect(page.get_by_role("heading", name="统一模型与任务运行控制台")).to_be_visible()
            access = page.get_by_role("region", name="运维访问控制")
            expect(access.get_by_text("已配置 · 只读指标", exact=True)).to_be_visible()
            access.get_by_text("允许读取的监控接口（9）", exact=True).click()
            expect(access.get_by_text("/api/v1/tasks/queue-summary", exact=True)).to_be_visible()
            storage = page.get_by_role("region", name="数据存储与备份")
            expect(storage.get_by_text("数据库总占用", exact=True)).to_be_visible()
            expect(storage.get_by_text("任务与交付", exact=True)).to_be_visible()
            page.screenshot(path=str(output / "storage-overview.png"), full_page=True)
            navigation = page.get_by_role("complementary", name="工作空间导航")
            search = page.get_by_role("textbox", name="搜索功能模块")
            search.fill("不存在的模块")
            expect(navigation.get_by_text("未找到匹配模块")).to_be_visible()
            search.fill("模型中心")
            navigation.get_by_role("button", name="模型中心", exact=True).click()
            expect(page.get_by_role("heading", name="模型中心", exact=True)).to_be_visible()
            residency = page.get_by_role("region", name="本地模型驻留监控")
            expect(residency.get_by_text("报告的模型驻留容量", exact=True)).to_be_visible()
            expect(residency.get_by_text("快照时间：", exact=False)).to_be_visible()
            page.screenshot(path=str(output / "model-residency.png"), full_page=True)
            # Real server snapshot above; use isolated browser fixtures below to exercise
            # resident rows and cancellation without downloading or mutating a real model.
            fixture = {"available": True, "models": [{"name": "ci-fixture:latest", "bytes": 4096, "vramBytes": None, "contextLength": 2048, "expiresAt": None}], "asOf": "2026-11-29T00:00:00Z", "message": None}
            pattern = "**/api/v1/ollama/residency"
            page.route(pattern, lambda route: route.fulfill(json=fixture))
            residency.get_by_role("button", name="刷新驻留状态").click()
            expect(residency.get_by_text("ci-fixture:latest", exact=True)).to_be_visible()
            residency.get_by_role("button", name="释放驻留", exact=True).click()
            confirm = residency.get_by_role("group", name="确认释放模型")
            expect(confirm).to_be_visible()
            confirm.get_by_role("button", name="取消", exact=True).click()
            expect(confirm).to_have_count(0)
            auto = residency.get_by_role("checkbox", name="每 15 秒刷新")
            expect(auto).not_to_be_checked()
            auto.check()
            expect(auto).to_be_checked()
            expect(residency.get_by_text("自动刷新仅在页面可见", exact=False)).to_be_visible()
            auto.uncheck()
            expect(auto).not_to_be_checked()
            expect(residency.get_by_role("button", name="刷新驻留状态")).to_be_enabled()
            page.set_viewport_size({"width": 390, "height": 844})
            expect(residency.get_by_text("ci-fixture:latest", exact=True)).to_be_visible()
            page.screenshot(path=str(output / "model-residency-mobile-fixture.png"), full_page=True)
            page.set_viewport_size({"width": 1440, "height": 900})
            page.unroute(pattern)
            with page.expect_response(lambda response: response.url.endswith("/api/v1/ollama/residency")) as actual:
                residency.get_by_role("button", name="刷新驻留状态").click()
            assert actual.value.ok
            observed = actual.value.json()
            if observed["available"]:
                expect(residency.get_by_text("ci-fixture:latest", exact=True)).to_have_count(0)
            else:
                expect(residency.get_by_text("ci-fixture:latest", exact=True)).to_be_visible()
                expect(residency.get_by_text("下方为上次成功快照", exact=False)).to_be_visible()
                expect(residency.get_by_role("button", name="释放驻留", exact=True)).to_be_disabled()
            # A fresh successful empty snapshot must replace stale evidence.
            page.route(pattern, lambda route: route.fulfill(json={**fixture, "models": []}))
            residency.get_by_role("button", name="刷新驻留状态").click()
            expect(residency.get_by_text("ci-fixture:latest", exact=True)).to_have_count(0)
            expect(residency.get_by_text("当前没有驻留模型", exact=False)).to_be_visible()
            page.unroute(pattern)
            # Controlled read-only fixture: no model download or inference.
            inventory_pattern = "**/api/v1/ollama"
            details_pattern = "**/api/v1/ollama/models/details?model=*"
            page.route(inventory_pattern, lambda route: route.fulfill(json={"available":True,"version":"fixture","models":[{"name":"ci-details:latest","size":4096,"modifiedAt":None,"family":"qwen","parameterSize":"4B","quantizationLevel":"Q4_K_M"}],"message":None}))
            page.route(details_pattern, lambda route: route.fulfill(json={"model":"ci-details:latest","architecture":"qwen","format":"gguf","family":"qwen","parameterSize":"4B","quantizationLevel":"Q4_K_M","contextLength":32768,"capabilities":["completion","tools"],"asOf":"2026-11-29T00:00:00Z"}))
            page.get_by_role("heading", name="内置本地模型引擎", exact=True).locator("../..").get_by_role("button", name="刷新", exact=True).click()
            expect(page.get_by_text("ci-details:latest", exact=True)).to_be_visible()
            page.get_by_role("button", name="模型详情", exact=True).click()
            details = page.get_by_role("region", name="本地模型详情")
            expect(details.get_by_text("声明上下文上限", exact=True)).to_be_visible()
            expect(details.get_by_text("尚未接入 ACX", exact=True)).to_be_visible()
            expect(details.get_by_text("工具调用", exact=True)).to_be_visible()
            page.screenshot(path=str(output / "model-details-fixture.png"), full_page=True)
            details.get_by_role("button", name="关闭", exact=True).click()
            expect(details).to_have_count(0)
            page.unroute(details_pattern)
            page.unroute(inventory_pattern)
            history = page.get_by_role("region", name="模型下载历史")
            expect(history.get_by_text("没有符合条件的下载记录。", exact=True)).to_be_visible()
            expect(history.get_by_text("最近记录", exact=True)).to_be_visible()
            history.get_by_role("combobox", name="筛选下载状态").select_option("INTERRUPTED")
            expect(history.get_by_text("没有符合条件的下载记录。", exact=True)).to_be_visible()
            expect(page.get_by_role("heading", name="模型网关资源")).to_be_visible()
            performance = page.get_by_role("region", name="推理性能采样")
            expect(performance.get_by_text("本地 · 同步", exact=True)).to_be_visible()
            expect(performance.get_by_text("暂无请求样本", exact=True)).to_have_count(4)
            expect(performance.get_by_text("窗口样本总数", exact=True)).to_be_visible()
            with page.expect_download() as performance_download:
                performance.get_by_role("button", name="导出诊断", exact=True).click()
            import json
            diagnostic = json.loads(performance_download.value.path().read_text(encoding="utf-8"))
            assert diagnostic["schema"] == "acx-gateway-performance-v1"
            assert diagnostic["summary"]["count"] == 0 and diagnostic["summary"]["successRate"] is None
            assert len(diagnostic["groups"]) == 4
            page.screenshot(path=str(output / "gateway-performance.png"), full_page=True)
            navigation.get_by_role("button", name="任务中心", exact=True).click()
            expect(page.get_by_role("heading", name="任务中心", exact=True)).to_be_visible()
            dispatch = page.get_by_role("region", name="任务调度控制")
            expect(dispatch.get_by_text("未暂停", exact=True)).to_be_visible()
            dispatch.get_by_placeholder("例如：维护窗口、异常调用排查").fill("CI dispatch pause")
            page.once("dialog", lambda dialog: dialog.accept())
            dispatch.get_by_role("button", name="暂停任务调度").click()
            expect(dispatch.get_by_text("已暂停", exact=True)).to_be_visible()
            expect(dispatch.get_by_placeholder("例如：维护窗口、异常调用排查")).to_be_enabled()
            dispatch.get_by_placeholder("例如：维护窗口、异常调用排查").fill("CI dispatch resume")
            page.once("dialog", lambda dialog: dialog.accept())
            dispatch.get_by_role("button", name="恢复任务调度").click()
            expect(dispatch.get_by_text("未暂停", exact=True)).to_be_visible()
            queue = page.get_by_role("region", name="全量任务队列")
            expect(queue.get_by_role("progressbar", name="任务节点租约容量")).to_be_visible()
            expect(queue.get_by_text("任务总数", exact=True)).to_be_visible()
            expect(queue.locator(".queue-kpis").get_by_text("1", exact=True)).to_have_count(2)
            page.screenshot(path=str(output / "task-queue.png"), full_page=True)
            refresh = page.get_by_role("button", name="刷新当前页", exact=True)
            expect(refresh).to_be_enabled()
            refresh.click()
            expect(refresh).to_be_enabled()
            page.locator(".task-item").filter(has_text="CI artifact fixture").click()
            expect(page.get_by_role("heading", name="最终交付结果")).to_be_visible()
            with page.expect_download() as pending_download:
                page.get_by_role("button", name="下载已归档 TXT", exact=True).click()
            download = pending_download.value
            assert download.suggested_filename == "acx-result-00000000-0000-0000-0000-000000000042.txt"
            assert download.path().read_bytes() == b"CI artifact content"
            expect(page.get_by_role("button", name="下载文件 CI artifact fixture", exact=True)).to_be_visible()
            page.get_by_role("button", name="刷新交付文件", exact=True).click()
            expect(page.get_by_role("button", name="下载文件 CI artifact fixture", exact=True)).to_be_enabled()
            page.get_by_role("textbox", name="搜索交付文件").fill("CI artifact")
            page.get_by_role("button", name="查找文件", exact=True).click()
            library_download = page.get_by_role("button", name="下载文件 CI artifact fixture", exact=True)
            expect(library_download).to_be_enabled()
            with page.expect_download() as library_event:
                library_download.click()
            assert library_event.value.path().read_bytes() == b"CI artifact content"
            page.get_by_role("combobox", name="文件库下载格式").select_option("DOCX")
            with page.expect_download() as word_event:
                library_download.click()
            import zipfile
            assert word_event.value.suggested_filename.endswith(".docx")
            with zipfile.ZipFile(word_event.value.path()) as package:
                assert set(package.namelist()) == {"[Content_Types].xml", "_rels/.rels", "word/document.xml"}
                assert b"CI artifact content" in package.read("word/document.xml")
            page.get_by_role("combobox", name="文件库下载格式").select_option("XLSX")
            with page.expect_download() as excel_event:
                library_download.click()
            assert excel_event.value.suggested_filename.endswith(".xlsx")
            with zipfile.ZipFile(excel_event.value.path()) as package:
                assert b"CI artifact content" in package.read("xl/worksheets/sheet1.xml")
            page.get_by_role("combobox", name="文件库下载格式").select_option("PPTX")
            with page.expect_download() as ppt_event:
                library_download.click()
            assert ppt_event.value.suggested_filename.endswith(".pptx")
            with zipfile.ZipFile(ppt_event.value.path()) as package:
                assert "ppt/presentation.xml" in package.namelist()
                assert b"CI artifact content" in package.read("ppt/slides/slide1.xml")
            page.get_by_role("combobox", name="文件库下载格式").select_option("PDF")
            with page.expect_download() as pdf_event:
                library_download.click()
            assert pdf_event.value.suggested_filename.endswith(".pdf")
            assert pdf_event.value.path().read_bytes().startswith(b"%PDF-")
            page.get_by_role("combobox", name="文件库下载格式").select_option("MD")
            with page.expect_download() as markdown_event:
                library_download.click()
            assert markdown_event.value.suggested_filename.endswith(".md")
            assert markdown_event.value.path().read_bytes() == b"CI artifact content"
            page.get_by_role("combobox", name="文件库下载格式").select_option("ZIP")
            with page.expect_download() as bundle_event:
                library_download.click()
            import hashlib
            with zipfile.ZipFile(bundle_event.value.path()) as package:
                assert set(package.namelist()) == {"result.txt", "manifest-sha256.txt"}
                payload = package.read("result.txt")
                assert payload == b"CI artifact content"
                assert package.read("manifest-sha256.txt").decode() == hashlib.sha256(payload).hexdigest() + "  result.txt\n"
            page.get_by_role("button", name="预览文件 CI artifact fixture", exact=True).click()
            expect(page.get_by_role("region", name="归档原文预览").locator("pre")).to_have_text("CI artifact content")
            expect(page.get_by_role("region", name="归档原文预览").get_by_role("status")).to_have_text("浏览器 SHA-256 校验通过")
            page.get_by_text("归档 SHA-256 指纹", exact=True).click()
            expect(page.get_by_role("region", name="归档原文预览").locator("code")).to_be_visible()
            page.screenshot(path=str(output / "artifact-library.png"), full_page=True)
            navigation.get_by_role("button", name="评测实验室", exact=True).click()
            evaluation_policy = page.get_by_role("region", name="评测调度控制")
            expect(evaluation_policy.get_by_text("未暂停", exact=True)).to_be_visible()
            evaluation_policy.get_by_placeholder("例如：维护窗口、异常调用排查").fill("CI evaluation pause")
            page.once("dialog", lambda dialog: dialog.accept())
            evaluation_policy.get_by_role("button", name="暂停评测调度").click()
            expect(evaluation_policy.get_by_text("已暂停", exact=True)).to_be_visible()
            evaluation_policy.get_by_placeholder("例如：维护窗口、异常调用排查").fill("CI evaluation resume")
            page.once("dialog", lambda dialog: dialog.accept())
            evaluation_policy.get_by_role("button", name="恢复评测调度").click()
            expect(evaluation_policy.get_by_text("未暂停", exact=True)).to_be_visible()
            page.screenshot(path=str(output / "evaluation-dispatch.png"), full_page=True)
            navigation.get_by_role("button", name="技能中心", exact=True).click()
            expect(page.get_by_role("heading", name="文本技能库", exact=True)).to_be_visible()
            page.screenshot(path=str(output / "skills-center.png"), full_page=True)
            navigation.get_by_role("button", name="工具中心", exact=True).click()
            policy = page.get_by_role("region", name="远程执行安全策略")
            expect(policy.get_by_text("未暂停", exact=True)).to_be_visible()
            expect(policy.get_by_role("button", name="暂停远程执行")).to_be_disabled()
            policy.get_by_placeholder("例如：维护窗口、异常调用排查").fill("CI browser pause")
            page.once("dialog", lambda dialog: dialog.accept())
            policy.get_by_role("button", name="暂停远程执行").click()
            expect(policy.get_by_text("已暂停", exact=True)).to_be_visible()
            policy.get_by_placeholder("例如：维护窗口、异常调用排查").fill("CI browser resume")
            page.once("dialog", lambda dialog: dialog.accept())
            policy.get_by_role("button", name="恢复远程执行").click()
            expect(policy.get_by_text("未暂停", exact=True)).to_be_visible()
            audit = page.get_by_role("region", name="工具运行统计")
            expect(audit.get_by_role("heading", name="工具运行统计")).to_be_visible()
            expect(audit.get_by_text("本地工具", exact=True)).to_be_visible()
            audit.get_by_role("combobox", name="工具统计时间范围").select_option("168")
            expect(audit.get_by_text("MCP 远程工具", exact=True)).to_be_visible()
            expect(audit.get_by_text("快照时间：", exact=False)).to_be_visible()
            page.screenshot(path=str(output / "tool-audit.png"), full_page=True)
            logout = page.get_by_role("button", name="退出", exact=True)
            logout.click()
            expect(login).to_be_visible()
            expect(password).to_have_value("")
            expect(navigation.get_by_role("button", name="任务中心", exact=True)).to_be_disabled()
            page.reload(wait_until="domcontentloaded")
            expect(login).to_be_visible()
            expect(password).to_have_value("")
            assert not page_errors, f"Unhandled browser errors: {page_errors}"
            print("Browser smoke passed: authentication, navigation, task refresh, authenticated artifact byte download, logout, reload")
        except Exception:
            page.screenshot(path=str(output / "failure.png"), full_page=True)
            raise
        finally:
            (output / "page-errors.txt").write_text("\n".join(page_errors), encoding="utf-8")
            context.close()
            browser.close()

if __name__ == "__main__":
    main()
