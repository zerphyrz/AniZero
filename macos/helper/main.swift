// What Java can't do on a Mac: web pages and Touch ID. MacHelper, MacWebProcess and MacWebEngine
// start this program and talk to it, with one JSON object on each line.

import AppKit
import LocalAuthentication
import WebKit

typealias Message = [String: Any]

let output = NSLock()

func send(_ type: String, _ values: Message = [:]) {
    var message = values
    message["type"] = type
    guard JSONSerialization.isValidJSONObject(message), var line = try? JSONSerialization.data(withJSONObject: message) else { return }
    line.append(10)
    output.lock()
    defer { output.unlock() }
    // Nobody reads it anymore when this fails
    do { try FileHandle.standardOutput.write(contentsOf: line) } catch { exit(0) }
}

/// The value as JSON, also when it's only a text or a number.
func json(_ value: Any?) -> String {
    // Dates and numbers like NaN would end this program
    guard let value, JSONSerialization.isValidJSONObject([value]), let data = try? JSONSerialization.data(withJSONObject: [value]),
          let text = String(data: data, encoding: .utf8) else { return "null" }
    return String(text.dropFirst().dropLast())
}

func authenticate(_ reason: String) -> Never {
    let context = LAContext()
    var error: NSError?
    guard context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &error) else { exit(2) }
    context.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: reason) { success, _ in
        exit(success ? 0 : 1)
    }
    RunLoop.main.run()
    exit(1)
}

@MainActor
final class Page: NSObject, WKNavigationDelegate, WKUIDelegate, WKScriptMessageHandler, WKHTTPCookieStoreObserver {
    let isShown: Bool
    let view: WKWebView
    private let window: NSWindow
    private var controls: Controls?
    private var interfaces: [String: [String]] = [:]
    private var calls: [String: (String?) -> Void] = [:]
    private var nextCall = 0
    private var observations: [NSKeyValueObservation] = []
    private var cookieChange: Task<Void, Never>?
    private var lastUrl = ""

    init(isShown: Bool) {
        self.isShown = isShown
        let configuration = WKWebViewConfiguration()
        // The app keeps the cookies
        configuration.websiteDataStore = .nonPersistent()
        configuration.preferences.javaScriptCanOpenWindowsAutomatically = true
        configuration.mediaTypesRequiringUserActionForPlayback = isShown ? .all : []
        let size = NSRect(x: 0, y: 0, width: 1100, height: 760)
        view = WKWebView(frame: size, configuration: configuration)
        view.allowsBackForwardNavigationGestures = true
        window = NSWindow(
            contentRect: size,
            styleMask: isShown ? [.titled, .closable, .resizable, .miniaturizable] : [.borderless],
            backing: .buffered,
            defer: false
        )
        super.init()
        window.isReleasedWhenClosed = false
        window.contentView = view
        view.navigationDelegate = self
        view.uiDelegate = self
        view.configuration.userContentController.add(self, name: "anizero")
        view.configuration.websiteDataStore.httpCookieStore.add(self)
        updateScripts()
        if isShown { show() } else { hide() }
    }

    private func show() {
        let controls = Controls(page: self)
        self.controls = controls
        window.toolbar = controls.toolbar
        window.toolbarStyle = .unified
        window.delegate = controls
        window.center()
        window.makeKeyAndOrderFront(nil)
        window.makeFirstResponder(view)
        observations = [
            view.observe(\.title) { [weak self] view, _ in
                MainActor.assumeIsolated {
                    if let title = view.title, !title.isEmpty { self?.window.title = title }
                }
            },
            view.observe(\.url) { [weak self] view, _ in
                MainActor.assumeIsolated { self?.window.subtitle = view.url?.absoluteString ?? "" }
            },
            view.observe(\.canGoBack) { [weak self] _, _ in MainActor.assumeIsolated { self?.updateControls() } },
            view.observe(\.canGoForward) { [weak self] _, _ in MainActor.assumeIsolated { self?.updateControls() } },
        ]
    }

    private func updateControls() {
        window.toolbar?.validateVisibleItems()
    }

    /// Pages only run at full speed when they are in a window, so there is one far away from the screen.
    private func hide() {
        window.alphaValue = 0
        window.ignoresMouseEvents = true
        window.setFrameOrigin(NSPoint(x: -20000, y: -20000))
        window.orderFrontRegardless()
        call("_setWindowOcclusionDetectionEnabled:", 0)
        // A video in it shouldn't be heard: _WKMediaAudioMuted
        call("_setPageMuted:", 1)
    }

    private func call(_ name: String, _ value: Int) {
        let selector = NSSelectorFromString(name)
        guard view.responds(to: selector), let method = view.method(for: selector) else { return }
        typealias Function = @convention(c) (AnyObject, Selector, Int) -> Void
        unsafeBitCast(method, to: Function.self)(view, selector, value)
    }

    // MARK: Messages of the app

    func receive(_ message: Message) async {
        let text = { (name: String) in message[name] as? String }
        switch message["type"] as? String {
        case "cookies": await setCookies(message["cookies"] as? [Message] ?? [])
        case "load":
            if let title = text("title"), !title.isEmpty { window.title = title }
            view.customUserAgent = text("userAgent")
            guard let address = text("url"), let url = URL(string: address) else { return }
            var request = URLRequest(url: url)
            for (name, value) in message["headers"] as? [String: String] ?? [:] {
                request.setValue(value, forHTTPHeaderField: name)
            }
            view.load(request)
        case "html":
            view.customUserAgent = text("userAgent")
            view.loadHTMLString(text("html") ?? "", baseURL: text("url").flatMap(URL.init(string:)))
        case "eval":
            let id = message["id"] ?? 0
            view.evaluateJavaScript(text("script") ?? "") { value, _ in
                send("result", ["id": "\(id)", "value": json(value)])
            }
        case "interface":
            guard let name = text("name") else { return }
            interfaces[name] = message["methods"] as? [String] ?? []
            updateScripts()
        case "removeInterface":
            interfaces[text("name") ?? ""] = nil
            updateScripts()
        case "reply":
            calls.removeValue(forKey: text("id") ?? "")?(json(message["value"]))
        case "stop": view.stopLoading()
        default: break
        }
    }

    // MARK: Scripts

    private func updateScripts() {
        let controller = view.configuration.userContentController
        controller.removeAllUserScripts()
        // Android asks extensions about every request, which is how they find videos
        if !isShown { controller.addUserScript(WKUserScript(source: requestScript, injectionTime: .atDocumentStart, forMainFrameOnly: false)) }
        for (name, methods) in interfaces {
            controller.addUserScript(
                WKUserScript(source: interfaceScript(name, methods), injectionTime: .atDocumentStart, forMainFrameOnly: false)
            )
        }
    }

    /// The functions give their result at once on Android, only a prompt waits for an answer here.
    private func interfaceScript(_ name: String, _ methods: [String]) -> String {
        """
        (() => {
            const ask = window.prompt.bind(window), object = {};
            for (const method of \(json(methods))) {
                object[method] = (...values) => {
                    const answer = ask("anizero:" + JSON.stringify({ name: \(json(name)), method, arguments: values }));
                    return answer === null ? undefined : JSON.parse(answer);
                };
            }
            window[\(json(name))] = object;
        })();
        """
    }

    private let requestScript = """
    (() => {
        const handler = window.webkit.messageHandlers.anizero;
        const seen = new Set();
        const tell = (url, method, headers) => {
            try { url = new URL(url, document.baseURI).href } catch { return }
            if (!url.startsWith("http")) return;
            seen.add(url);
            handler.postMessage({ url, method: method || "GET", headers: headers || {} });
        };
        const list = headers => {
            try { return Object.fromEntries(new Headers(headers || {}).entries()) } catch { return {} }
        };
        const originalFetch = window.fetch;
        window.fetch = function (input, init) {
            const request = input instanceof Request ? input : null;
            tell(request ? request.url : input, (init && init.method) || (request && request.method),
                { ...(request ? list(request.headers) : {}), ...list(init && init.headers) });
            return originalFetch.apply(this, arguments);
        };
        const { open, send, setRequestHeader } = XMLHttpRequest.prototype;
        const requests = new WeakMap();
        XMLHttpRequest.prototype.open = function (method, url) {
            requests.set(this, { method, url, headers: {} });
            return open.apply(this, arguments);
        };
        XMLHttpRequest.prototype.setRequestHeader = function (name, value) {
            const request = requests.get(this);
            if (request) request.headers[name] = value;
            return setRequestHeader.apply(this, arguments);
        };
        XMLHttpRequest.prototype.send = function () {
            const request = requests.get(this);
            if (request) tell(request.url, request.method, request.headers);
            return send.apply(this, arguments);
        };
        // Some extensions read what their scripts write there
        for (const level of ["log", "info", "warn", "error", "debug"]) {
            const write = console[level];
            console[level] = function (...values) {
                handler.postMessage({ level, text: values.map(String).join(" "), url: location.href });
                return write.apply(this, values);
            };
        }
        const source = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, "src");
        Object.defineProperty(HTMLMediaElement.prototype, "src", {
            ...source,
            set(value) { tell(String(value)); source.set.call(this, value) },
        });
        new PerformanceObserver(all => {
            for (const entry of all.getEntries()) if (!seen.has(entry.name)) tell(entry.name);
        }).observe({ type: "resource", buffered: true });
    })();
    """

    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let body = message.body as? Message, let url = body["url"] as? String else { return }
        if let level = body["level"] as? String {
            return send("console", ["level": level, "text": body["text"] as? String ?? "", "url": url])
        }
        var headers = body["headers"] as? [String: String] ?? [:]
        // WebKit adds these later, Android has them already
        headers["User-Agent"] = headers["User-Agent"] ?? view.customUserAgent
        // Some frames have no request, although it isn't optional
        let request = message.frameInfo.value(forKey: "request") as? NSURLRequest
        if headers["Referer"] == nil, let page = request?.url, page.scheme?.hasPrefix("http") == true {
            headers["Referer"] = page.absoluteString
        }
        send("request", ["url": url, "method": body["method"] ?? "GET", "headers": headers, "main": "false"])
    }

    // MARK: Cookies

    private var store: WKHTTPCookieStore { view.configuration.websiteDataStore.httpCookieStore }

    private func setCookies(_ cookies: [Message]) async {
        for cookie in cookies {
            guard let name = cookie["name"] as? String, let domain = cookie["domain"] as? String else { continue }
            var properties: [HTTPCookiePropertyKey: Any] = [
                .name: name,
                .value: cookie["value"] as? String ?? "",
                .domain: domain,
                .path: cookie["path"] as? String ?? "/",
            ]
            if name.hasPrefix("__") { properties[.secure] = "TRUE" }
            if let expires = (cookie["expires"] as? NSNumber)?.doubleValue, expires > 0 {
                properties[.expires] = Date(timeIntervalSince1970: expires / 1000)
            }
            if let made = HTTPCookie(properties: properties) { await store.setCookie(made) }
        }
    }

    func sendCookies() async {
        let cookies = await store.allCookies().map { cookie -> Message in
            [
                "domain": cookie.domain,
                "path": cookie.path,
                "name": cookie.name,
                "value": cookie.value,
                "expires": (cookie.expiresDate?.timeIntervalSince1970 ?? 0) * 1000,
            ]
        }
        send("cookies", ["cookies": cookies])
    }

    nonisolated func cookiesDidChange(in cookieStore: WKHTTPCookieStore) {
        Task { @MainActor in
            // Many change at the same time
            cookieChange?.cancel()
            cookieChange = Task {
                try? await Task.sleep(for: .milliseconds(200))
                if !Task.isCancelled { await sendCookies() }
            }
        }
    }

    func clearCookies() {
        Task {
            await view.configuration.websiteDataStore.removeData(
                ofTypes: WKWebsiteDataStore.allWebsiteDataTypes(), modifiedSince: .distantPast
            )
            send("clearCookies")
            view.reload()
        }
    }

    // MARK: Loading

    func webView(_ view: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
        lastUrl = view.url?.absoluteString ?? lastUrl
        send("started", ["url": lastUrl])
    }

    func webView(_ view: WKWebView, didFinish navigation: WKNavigation!) {
        finish()
    }

    private func finish() {
        let url = view.url?.absoluteString ?? lastUrl
        let title = view.title ?? ""
        Task {
            await sendCookies()
            send("finished", ["url": url, "title": title])
        }
    }

    func webView(_ view: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        fail(error)
    }

    func webView(_ view: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        fail(error)
    }

    private func fail(_ error: Error) {
        let error = error as NSError
        // Another page was opened before this one was finished
        if error.code == NSURLErrorCancelled || error.domain == "WebKitErrorDomain" { return }
        // The numbers of Android's WebViewClient
        let code = switch error.code {
        case NSURLErrorCannotFindHost, NSURLErrorDNSLookupFailed, NSURLErrorNotConnectedToInternet: -2
        case NSURLErrorCannotConnectToHost, NSURLErrorNetworkConnectionLost: -6
        case NSURLErrorTimedOut: -8
        case NSURLErrorSecureConnectionFailed: -11
        default: -1
        }
        let url = error.userInfo[NSURLErrorFailingURLStringErrorKey] as? String ?? lastUrl
        send("error", ["url": url, "code": code, "text": error.localizedDescription, "main": "true"])
        if isShown {
            let text = error.localizedDescription.replacingOccurrences(of: "<", with: "&lt;")
            view.loadHTMLString("<body style='font: -apple-system-body; padding: 2em; color-scheme: light dark'>\(text)", baseURL: nil)
        } else {
            finish()
        }
    }

    func webView(
        _ view: WKWebView, decidePolicyFor navigation: WKNavigationAction
    ) async -> WKNavigationActionPolicy {
        guard let url = navigation.request.url, let scheme = url.scheme else { return .cancel }
        if ["http", "https", "about", "data", "blob", "file"].contains(scheme) {
            if !isShown, scheme.hasPrefix("http") {
                send("request", [
                    "url": url.absoluteString,
                    "method": navigation.request.httpMethod ?? "GET",
                    "headers": navigation.request.allHTTPHeaderFields ?? [:],
                    "main": navigation.targetFrame?.isMainFrame == true ? "true" : "false",
                ])
            }
            return .allow
        }
        // Links for apps
        if isShown, navigation.navigationType == .linkActivated { send("browser", ["url": url.absoluteString]) }
        return .cancel
    }

    func webView(
        _ view: WKWebView, decidePolicyFor response: WKNavigationResponse
    ) async -> WKNavigationResponsePolicy {
        if response.isForMainFrame, let answer = response.response as? HTTPURLResponse, answer.statusCode >= 400 {
            send("status", ["url": answer.url?.absoluteString ?? lastUrl, "code": answer.statusCode, "main": "true"])
        }
        return response.canShowMIMEType ? .allow : .cancel
    }

    func webViewWebContentProcessDidTerminate(_ view: WKWebView) {
        if isShown { view.reload() } else { finish() }
    }

    // MARK: Questions of a page

    func webView(
        _ view: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
        for navigation: WKNavigationAction, windowFeatures: WKWindowFeatures
    ) -> WKWebView? {
        // Extra windows of a hidden page are only advertisements
        if isShown { view.load(navigation.request) }
        return nil
    }

    func webView(
        _ view: WKWebView, runJavaScriptTextInputPanelWithPrompt prompt: String, defaultText: String?,
        initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping (String?) -> Void
    ) {
        if prompt.hasPrefix("anizero:"), let data = prompt.dropFirst("anizero:".count).data(using: .utf8),
           var message = try? JSONSerialization.jsonObject(with: data) as? Message {
            nextCall += 1
            let id = "\(nextCall)"
            calls[id] = completionHandler
            message["id"] = id
            send("call", message)
            return
        }
        guard isShown else { return completionHandler(nil) }
        let field = NSTextField(string: defaultText ?? "")
        field.frame = NSRect(x: 0, y: 0, width: 260, height: 24)
        let alert = NSAlert()
        alert.messageText = prompt
        alert.accessoryView = field
        alert.addButton(withTitle: "OK")
        alert.addButton(withTitle: "Cancel")
        alert.beginSheetModal(for: window) { completionHandler($0 == .alertFirstButtonReturn ? field.stringValue : nil) }
    }

    func webView(
        _ view: WKWebView, runJavaScriptAlertPanelWithMessage message: String,
        initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping () -> Void
    ) {
        guard isShown else { return completionHandler() }
        let alert = NSAlert()
        alert.messageText = message
        alert.beginSheetModal(for: window) { _ in completionHandler() }
    }

    func webView(
        _ view: WKWebView, runJavaScriptConfirmPanelWithMessage message: String,
        initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping (Bool) -> Void
    ) {
        guard isShown else { return completionHandler(true) }
        let alert = NSAlert()
        alert.messageText = message
        alert.addButton(withTitle: "OK")
        alert.addButton(withTitle: "Cancel")
        alert.beginSheetModal(for: window) { completionHandler($0 == .alertFirstButtonReturn) }
    }

    func webView(
        _ view: WKWebView, runOpenPanelWith parameters: WKOpenPanelParameters,
        initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping ([URL]?) -> Void
    ) {
        guard isShown else { return completionHandler(nil) }
        let panel = NSOpenPanel()
        panel.allowsMultipleSelection = parameters.allowsMultipleSelection
        panel.canChooseDirectories = parameters.allowsDirectories
        panel.beginSheetModal(for: window) { completionHandler($0 == .OK ? panel.urls : nil) }
    }
}

/// The buttons above a page.
@MainActor
final class Controls: NSObject, NSToolbarDelegate, NSToolbarItemValidation, NSWindowDelegate {
    private unowned let page: Page
    let toolbar = NSToolbar(identifier: "web")

    private struct Button {
        let label: String
        let symbol: String
        let action: Selector
    }

    private let buttons: [(NSToolbarItem.Identifier, Button)] = [
        (.init("back"), Button(label: "Back", symbol: "chevron.left", action: #selector(goBack))),
        (.init("forward"), Button(label: "Forward", symbol: "chevron.right", action: #selector(goForward))),
        (.init("reload"), Button(label: "Reload", symbol: "arrow.clockwise", action: #selector(reload))),
        (.init("copy"), Button(label: "Copy link", symbol: "link", action: #selector(copyLink))),
        (.init("browser"), Button(label: "Open in browser", symbol: "safari", action: #selector(openBrowser))),
        (.init("cookies"), Button(label: "Clear cookies", symbol: "trash", action: #selector(clearCookies))),
    ]

    init(page: Page) {
        self.page = page
        super.init()
        toolbar.delegate = self
        toolbar.displayMode = .iconOnly
    }

    func toolbarDefaultItemIdentifiers(_ toolbar: NSToolbar) -> [NSToolbarItem.Identifier] { buttons.map(\.0) }
    func toolbarAllowedItemIdentifiers(_ toolbar: NSToolbar) -> [NSToolbarItem.Identifier] { buttons.map(\.0) }

    func toolbar(
        _ toolbar: NSToolbar, itemForItemIdentifier identifier: NSToolbarItem.Identifier,
        willBeInsertedIntoToolbar flag: Bool
    ) -> NSToolbarItem? {
        guard let button = buttons.first(where: { $0.0 == identifier })?.1 else { return nil }
        let item = NSToolbarItem(itemIdentifier: identifier)
        item.label = button.label
        item.toolTip = button.label
        item.image = NSImage(systemSymbolName: button.symbol, accessibilityDescription: button.label)
        item.isBordered = true
        item.target = self
        item.action = button.action
        return item
    }

    func validateToolbarItem(_ item: NSToolbarItem) -> Bool {
        switch item.itemIdentifier.rawValue {
        case "back": page.view.canGoBack
        case "forward": page.view.canGoForward
        default: true
        }
    }

    @objc func goBack() { page.view.goBack() }
    @objc func goForward() { page.view.goForward() }
    @objc func reload() { page.view.reload() }
    @objc func clearCookies() { page.clearCookies() }

    @objc func copyLink() {
        NSPasteboard.general.clearContents()
        NSPasteboard.general.setString(page.view.url?.absoluteString ?? "", forType: .string)
    }

    @objc func openBrowser() {
        if let url = page.view.url { send("browser", ["url": url.absoluteString]) }
    }

    func windowWillClose(_ notification: Notification) {
        Task {
            await page.sendCookies()
            exit(0)
        }
    }
}

/// Without these the keys for copying and pasting do nothing.
@MainActor
func makeMenu() -> NSMenu {
    let menu = NSMenu()
    func add(_ title: String, _ items: [(String, Selector, String)]) {
        let submenu = NSMenu(title: title)
        items.forEach { submenu.addItem(withTitle: $0.0, action: $0.1, keyEquivalent: $0.2) }
        let item = NSMenuItem()
        item.submenu = submenu
        menu.addItem(item)
    }
    add("AniZero", [("Quit", #selector(NSApplication.terminate(_:)), "q")])
    add("Edit", [
        ("Undo", Selector(("undo:")), "z"),
        ("Redo", Selector(("redo:")), "Z"),
        ("Cut", #selector(NSText.cut(_:)), "x"),
        ("Copy", #selector(NSText.copy(_:)), "c"),
        ("Paste", #selector(NSText.paste(_:)), "v"),
        ("Select All", #selector(NSText.selectAll(_:)), "a"),
    ])
    add("Window", [
        ("Close", #selector(NSWindow.performClose(_:)), "w"),
        ("Minimize", #selector(NSWindow.performMiniaturize(_:)), "m"),
        ("Reload", #selector(WKWebView.reload(_:)), "r"),
    ])
    return menu
}

let arguments = CommandLine.arguments
let mode = arguments.count > 1 ? arguments[1] : ""

switch mode {
case "authenticate":
    authenticate(arguments.count > 2 ? arguments[2] : "unlock AniZero")
case "web", "window":
    signal(SIGPIPE, SIG_IGN)
    MainActor.assumeIsolated {
        let app = NSApplication.shared
        app.setActivationPolicy(mode == "window" ? .accessory : .prohibited)
        app.mainMenu = makeMenu()
        let page = Page(isShown: mode == "window")
        if mode == "window" { app.activate(ignoringOtherApps: true) }

        let (lines, input) = AsyncStream.makeStream(of: String.self)
        Thread.detachNewThread {
            while let line = readLine() { input.yield(line) }
            // The app has ended
            exit(0)
        }
        Task { @MainActor in
            // In their order: the cookies have to be there before the page is loaded
            for await line in lines {
                guard let data = line.data(using: .utf8),
                      let message = try? JSONSerialization.jsonObject(with: data) as? Message else { continue }
                await page.receive(message)
            }
        }
        app.run()
    }
default:
    FileHandle.standardError.write(Data("usage: anizero-helper authenticate|web|window\n".utf8))
    exit(64)
}
