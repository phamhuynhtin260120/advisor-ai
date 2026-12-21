/*
 * Khung chat Advisor AI de nhung vao website cua doanh nghiep.
 *
 *   <script src="https://<advisor-ai>/embed.js" data-tenant="goldifytech" defer></script>
 *
 * Tuy chon: data-color="#c8a24a" (mau chinh), data-position="left" (mac dinh ben phai).
 * Website can cho phep dia chi advisor-ai trong CSP: script-src va connect-src.
 * Khung chat nam trong Shadow DOM nen khong anh huong CSS cua website.
 */
(function () {
  "use strict";
  var script = document.currentScript;
  if (!script || window.__advisorAiLoaded) return;
  window.__advisorAiLoaded = true;

  var tenant = script.getAttribute("data-tenant");
  if (!tenant) return;
  var api = new URL(script.src).origin;
  var color = script.getAttribute("data-color") || "#5b2a86";
  var left = script.getAttribute("data-position") === "left";
  var storeKey = "advisor-ai:" + tenant;

  var history = [];
  try { history = JSON.parse(sessionStorage.getItem(storeKey)) || []; } catch (e) { history = []; }
  function save() {
    try { sessionStorage.setItem(storeKey, JSON.stringify(history.slice(-20))); } catch (e) { /* bo qua */ }
  }

  var host = document.createElement("div");
  host.setAttribute("data-advisor-ai", tenant);
  var root = host.attachShadow({ mode: "open" });
  var side = left ? "left" : "right";

  var style = document.createElement("style");
  style.textContent =
    ":host{all:initial}" +
    "*{box-sizing:border-box;font-family:system-ui,-apple-system,'Segoe UI',Roboto,sans-serif}" +
    ".fab{position:fixed;bottom:20px;" + side + ":20px;z-index:2147483000;width:56px;height:56px;border-radius:50%;border:0;cursor:pointer;background:" + color + ";color:#fff;box-shadow:0 6px 20px rgba(0,0,0,.25);display:flex;align-items:center;justify-content:center}" +
    ".fab svg{width:26px;height:26px}" +
    ".panel{position:fixed;bottom:88px;" + side + ":20px;z-index:2147483000;width:360px;max-width:calc(100vw - 24px);height:520px;max-height:calc(100vh - 110px);background:#fff;color:#1f1f1f;border-radius:14px;box-shadow:0 10px 40px rgba(0,0,0,.25);display:none;flex-direction:column;overflow:hidden}" +
    ".panel.open{display:flex}" +
    "header{background:" + color + ";color:#fff;padding:12px 14px;display:flex;align-items:center;gap:8px}" +
    "header strong{flex:1;font-size:15px}" +
    "header a,header button{color:#fff;font-size:12px;text-decoration:none;background:rgba(255,255,255,.18);border:0;border-radius:6px;padding:5px 8px;cursor:pointer}" +
    ".log{flex:1;overflow-y:auto;padding:14px;display:flex;flex-direction:column;gap:8px;background:#fafafa}" +
    ".msg{max-width:85%;padding:8px 12px;border-radius:14px;white-space:pre-wrap;line-height:1.45;font-size:14px;word-wrap:break-word}" +
    ".user{align-self:flex-end;background:" + color + ";color:#fff;border-bottom-right-radius:4px}" +
    ".assistant{align-self:flex-start;background:#ececf0;color:#1f1f1f;border-bottom-left-radius:4px}" +
    ".note{align-self:center;font-size:12px;color:#666;text-align:center}" +
    "form{display:flex;gap:8px;padding:10px;border-top:1px solid #eee;background:#fff}" +
    "input{flex:1;padding:10px 12px;border:1px solid #d0d0d6;border-radius:20px;font-size:14px;outline:none;color:#1f1f1f;background:#fff}" +
    "input:focus{border-color:" + color + "}" +
    "form button{border:0;border-radius:20px;padding:0 16px;background:" + color + ";color:#fff;font-size:14px;cursor:pointer}" +
    "form button:disabled{opacity:.5;cursor:default}" +
    ".foot{font-size:11px;color:#888;text-align:center;padding:0 10px 8px;background:#fff}" +
    "@media (max-width:480px){.panel{" + side + ":12px;bottom:84px;height:calc(100vh - 100px)}}";
  root.appendChild(style);

  var chatIcon = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/></svg>';
  var closeIcon = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true"><path d="M18 6 6 18M6 6l12 12"/></svg>';

  var fab = document.createElement("button");
  fab.className = "fab";
  fab.type = "button";
  fab.setAttribute("aria-label", "Mở khung chat tư vấn");
  fab.innerHTML = chatIcon;

  var panel = document.createElement("div");
  panel.className = "panel";
  panel.setAttribute("role", "dialog");
  panel.innerHTML =
    '<header><strong></strong><a class="zalo" target="_blank" rel="noopener">Zalo</a><a class="call">Gọi</a></header>' +
    '<div class="log" aria-live="polite"></div>' +
    '<form><input maxlength="1000" autocomplete="off" placeholder="Nhập câu hỏi…" aria-label="Tin nhắn"><button type="submit">Gửi</button></form>' +
    '<div class="foot">Trợ lý tự động, có thể nhầm. Cần chắc chắn hãy nhắn Zalo.</div>';
  root.appendChild(panel);
  root.appendChild(fab);

  var log = panel.querySelector(".log");
  var form = panel.querySelector("form");
  var input = panel.querySelector("input");
  var sendBtn = panel.querySelector("form button");
  var info = null;
  var busy = false;

  function bubble(role, text) {
    var div = document.createElement("div");
    div.className = "msg " + role;
    div.textContent = text;
    log.appendChild(div);
    log.scrollTop = log.scrollHeight;
    return div;
  }

  function render() {
    log.textContent = "";
    if (info) bubble("assistant", info.greeting);
    history.forEach(function (m) { bubble(m.role, m.content); });
  }

  function loadInfo() {
    if (info) return Promise.resolve(info);
    return fetch(api + "/api/tenants/" + encodeURIComponent(tenant))
      .then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); })
      .then(function (t) {
        info = t;
        panel.querySelector("header strong").textContent = t.name;
        var zalo = panel.querySelector(".zalo");
        if (t.zaloUrl) zalo.href = t.zaloUrl; else zalo.style.display = "none";
        var call = panel.querySelector(".call");
        if (t.phone) call.href = "tel:" + t.phone.replace(/\s/g, ""); else call.style.display = "none";
        return t;
      });
  }

  function toggle(open) {
    var isOpen = panel.classList.toggle("open", open);
    fab.innerHTML = isOpen ? closeIcon : chatIcon;
    fab.setAttribute("aria-label", isOpen ? "Đóng khung chat" : "Mở khung chat tư vấn");
    if (isOpen) {
      loadInfo().then(render, function () {
        log.textContent = "";
        bubble("note", "Khung chat đang bận, anh/chị vui lòng thử lại sau.");
      });
      setTimeout(function () { input.focus(); }, 50);
    }
  }
  fab.addEventListener("click", function () { toggle(!panel.classList.contains("open")); });

  form.addEventListener("submit", function (e) {
    e.preventDefault();
    var text = input.value.trim();
    if (!text || busy) return;
    busy = true;
    sendBtn.disabled = true;
    input.value = "";
    history.push({ role: "user", content: text });
    save();
    bubble("user", text);
    var out = bubble("assistant", "…");
    var answer = "";

    function finish() {
      if (answer) { history.push({ role: "assistant", content: answer }); save(); }
      busy = false;
      sendBtn.disabled = false;
      input.focus();
    }
    function fail(msg) {
      out.textContent = msg;
      // Bo tin nhan loi khoi lich su de lan sau gui lai duoc.
      history.pop();
      save();
      busy = false;
      sendBtn.disabled = false;
    }

    fetch(api + "/api/chat/" + encodeURIComponent(tenant), {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ messages: history }),
    }).then(function (res) {
      if (res.status === 429) return fail("Anh/chị gửi hơi nhanh, đợi một chút rồi nhắn lại giúp em nhé.");
      if (!res.ok || !res.body) return fail("Khung chat đang bận. Anh/chị nhắn Zalo giúp em nhé.");
      var reader = res.body.getReader();
      var decoder = new TextDecoder();
      var buffer = "";
      function pump() {
        return reader.read().then(function (r) {
          if (r.done) return finish();
          buffer += decoder.decode(r.value, { stream: true });
          var cut;
          while ((cut = buffer.indexOf("\n\n")) >= 0) {
            var block = buffer.slice(0, cut);
            buffer = buffer.slice(cut + 2);
            var ev = (block.match(/^event:(.*)$/m) || [])[1];
            ev = ev ? ev.trim() : "";
            var data = block.split("\n").filter(function (l) { return l.indexOf("data:") === 0; })
              .map(function (l) { return l.slice(5); }).join("\n");
            if (!data) continue;
            var json = JSON.parse(data);
            if (ev === "delta") { answer += json.t; out.textContent = answer; }
            if (ev === "error") { answer = json.message; out.textContent = answer; }
            if (ev === "done" && json.handoff) bubble("note", "Anh/chị bấm Zalo hoặc Gọi ở trên để gặp nhân viên nhé.");
            log.scrollTop = log.scrollHeight;
          }
          return pump();
        });
      }
      return pump();
    }).catch(function () { fail("Mất kết nối. Anh/chị thử lại hoặc nhắn Zalo giúp em nhé."); });
  });

  function mount() { document.body.appendChild(host); }
  if (document.body) mount(); else document.addEventListener("DOMContentLoaded", mount);
})();
