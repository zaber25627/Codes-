(function () {
  const input = document.getElementById("code-input");
  const highlight = document.getElementById("code-highlight");
  const highlightLayer = document.getElementById("highlight-layer");
  const gutter = document.getElementById("gutter");
  const scroller = document.getElementById("scroller");
  const activeLineBg = document.getElementById("active-line-bg");
  const acPopup = document.getElementById("autocomplete-popup");

  let currentLang = "html";
  let currentPath = "";
  let searchTerm = "";
  let undoStack = [];
  let redoStack = [];
  let suppressNotify = false;
  let foldedLines = new Set();
  let autoIndent = true;

  const COMPLETIONS = {
    php: [
      { label: "<?php", kind: "tag", insert: "<?php\n\n?>" },
      { label: "echo", kind: "kw", insert: "echo '';" },
      { label: "$_POST", kind: "var", insert: "$_POST['']" },
      { label: "$_GET", kind: "var", insert: "$_GET['']" },
      { label: "$_SESSION", kind: "var", insert: "$_SESSION['']" },
      { label: "session_start()", kind: "fn", insert: "session_start();" },
      { label: "json_encode()", kind: "fn", insert: "json_encode($data)" },
      { label: "header()", kind: "fn", insert: "header('Content-Type: application/json');" },
      { label: "require_once", kind: "kw", insert: "require_once '';" },
      { label: "PDO", kind: "class", insert: "new PDO('sqlite:app.db')" },
      { label: "htmlspecialchars()", kind: "fn", insert: "htmlspecialchars($val, ENT_QUOTES, 'UTF-8')" }
    ],
    html: [
      { label: "div", kind: "tag", insert: "<div class=\"\">\n  \n</div>" },
      { label: "section", kind: "tag", insert: "<section>\n  \n</section>" },
      { label: "button", kind: "tag", insert: "<button type=\"button\"></button>" },
      { label: "form", kind: "tag", insert: "<form method=\"POST\" action=\"\">\n  \n</form>" },
      { label: "input", kind: "tag", insert: "<input type=\"text\" name=\"\" />" },
      { label: "script", kind: "tag", insert: "<script src=\"app.js\"></script>" },
      { label: "link:css", kind: "tag", insert: "<link rel=\"stylesheet\" href=\"styles.css\" />" }
    ],
    css: [
      { label: "display: flex;", kind: "prop", insert: "display: flex;\n  align-items: center;\n  justify-content: space-between;" },
      { label: "display: grid;", kind: "prop", insert: "display: grid;\n  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));\n  gap: 1rem;" },
      { label: "border-radius:", kind: "prop", insert: "border-radius: 12px;" },
      { label: "backdrop-filter:", kind: "prop", insert: "backdrop-filter: blur(12px);" },
      { label: "@media", kind: "rule", insert: "@media (max-width: 768px) {\n  \n}" }
    ],
    js: [
      { label: "document.querySelector", kind: "dom", insert: "document.querySelector('')" },
      { label: "addEventListener", kind: "dom", insert: "addEventListener('click', (e) => {\n  \n});" },
      { label: "fetch()", kind: "api", insert: "const res = await fetch('');\nconst data = await res.json();" },
      { label: "console.log()", kind: "fn", insert: "console.log();" },
      { label: "function", kind: "kw", insert: "function name(params) {\n  \n}" }
    ],
    sql: [
      { label: "SELECT * FROM", kind: "kw", insert: "SELECT * FROM table_name WHERE id = 1;" },
      { label: "CREATE TABLE", kind: "kw", insert: "CREATE TABLE IF NOT EXISTS items (\n  id INTEGER PRIMARY KEY AUTOINCREMENT,\n  name TEXT NOT NULL\n);" },
      { label: "INSERT INTO", kind: "kw", insert: "INSERT INTO table_name (col1) VALUES ('val1');" },
      { label: "UPDATE", kind: "kw", insert: "UPDATE table_name SET col1 = 'val' WHERE id = 1;" }
    ]
  };

  function escapeHtml(s) {
    return s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
  }

  function highlightCode(text, lang) {
    let escaped = escapeHtml(text);
    // Comments first
    escaped = escaped.replace(/(\/\/[^\n]*|\/\*[\s\S]*?\*\/|#[^\n]*|--[^\n]*|&lt;!--[\s\S]*?--&gt;)/g, '<span class="tok-com">$1</span>');
    // Strings
    escaped = escaped.replace(/("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|`(?:\\.|[^`\\])*`)/g, '<span class="tok-str">$1</span>');
    // PHP variables
    if (lang === "php") {
      escaped = escaped.replace(/(\$[a-zA-Z_][a-zA-Z0-9_]*)/g, '<span class="tok-var">$1</span>');
    }
    // HTML / XML / JSX tags
    if (lang === "html" || lang === "php" || lang === "xml" || lang === "jsx" || lang === "tsx") {
      escaped = escaped.replace(/(&lt;\/?[a-zA-Z0-9_:-]+|\?&gt;|&lt;\?php|\/?&gt;)/g, '<span class="tok-tag">$1</span>');
    }
    // Keywords
    const kwRegex = lang === "sql"
      ? /\b(SELECT|FROM|WHERE|INSERT|INTO|VALUES|UPDATE|SET|DELETE|CREATE|TABLE|DROP|ALTER|JOIN|ON|GROUP|BY|ORDER|LIMIT|PRIMARY|KEY|INTEGER|TEXT|NOT|NULL|IF|EXISTS|AUTOINCREMENT)\b/gi
      : /\b(function|const|let|var|return|if|else|for|while|switch|case|break|import|export|from|default|class|extends|async|await|try|catch|throw|new|echo|print|require|require_once|include|include_once|namespace|use|public|private|protected|static|true|false|null|def|elif|pass)\b/g;
    escaped = escaped.replace(kwRegex, '<span class="tok-kw">$1</span>');
    // Numbers
    escaped = escaped.replace(/\b(\d+(?:\.\d+)?)\b/g, '<span class="tok-num">$1</span>');
    // Search highlight
    if (searchTerm) {
      const safe = escapeHtml(searchTerm).replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
      if (safe) {
        escaped = escaped.replace(new RegExp(safe, "gi"), '<span class="tok-match">$&</span>');
      }
    }
    return escaped + "\n";
  }

  function syncSizes() {
    highlightLayer.style.width = "auto";
    const w = Math.max(scroller.clientWidth, highlightLayer.scrollWidth + 24);
    const h = Math.max(scroller.clientHeight, highlightLayer.scrollHeight + 48);
    input.style.width = w + "px";
    input.style.height = h + "px";
  }

  function updateGutterAndLine() {
    const val = input.value;
    const lines = val.split("\n");
    const pos = input.selectionStart || 0;
    const before = val.slice(0, pos);
    const activeLine = before.split("\n").length;
    const col = pos - before.lastIndexOf("\n");

    const lineHeight = parseFloat(getComputedStyle(document.documentElement).getPropertyValue("--line-height")) || 20;
    activeLineBg.style.top = (10 + (activeLine - 1) * lineHeight) + "px";

    let html = "";
    for (let i = 1; i <= lines.length; i++) {
      const lineText = lines[i - 1];
      const foldable = /[\{\[\(]\s*$/.test(lineText) || /<\?php/.test(lineText);
      const foldMark = foldable ? (foldedLines.has(i) ? "+" : "▾") : "";
      html += `<div class="gutter-row ${i === activeLine ? "active" : ""}"><span class="fold-btn">${foldMark}</span><span>${i}</span></div>`;
    }
    gutter.innerHTML = html;
    gutter.scrollTop = scroller.scrollTop;

    if (window.NexaBridge && !suppressNotify) {
      window.NexaBridge.onCursorChanged(activeLine, col);
    }
  }

  function render() {
    highlight.innerHTML = highlightCode(input.value, currentLang);
    syncSizes();
    updateGutterAndLine();
  }

  function pushUndo() {
    if (undoStack.length > 80) undoStack.shift();
    undoStack.push(input.value);
    redoStack = [];
  }

  scroller.addEventListener("scroll", () => {
    gutter.scrollTop = scroller.scrollTop;
  });

  input.addEventListener("input", () => {
    render();
    if (window.NexaBridge && !suppressNotify) {
      window.NexaBridge.onContentChanged(currentPath, input.value);
    }
    maybeShowAutocomplete();
  });

  input.addEventListener("click", updateGutterAndLine);
  input.addEventListener("keyup", updateGutterAndLine);

  const PAIRS = { "(": ")", "{": "}", "[": "]", "\"": "\"", "'": "'" };
  input.addEventListener("keydown", (e) => {
    if (e.key === "Tab") {
      e.preventDefault();
      insertTextAtCursor("  ");
      return;
    }
    if (PAIRS[e.key]) {
      const start = input.selectionStart;
      const end = input.selectionEnd;
      if (start === end) {
        e.preventDefault();
        pushUndo();
        const close = PAIRS[e.key];
        const v = input.value;
        input.value = v.slice(0, start) + e.key + close + v.slice(end);
        input.selectionStart = input.selectionEnd = start + 1;
        input.dispatchEvent(new Event("input"));
        return;
      }
    }
    if (e.key === "Enter" && autoIndent) {
      const start = input.selectionStart;
      const v = input.value;
      const lineStart = v.lastIndexOf("\n", start - 1) + 1;
      const line = v.slice(lineStart, start);
      const indentMatch = line.match(/^\s*/);
      let indent = indentMatch ? indentMatch[0] : "";
      if (/[\{\(\[]\s*$/.test(line)) indent += "  ";
      if (indent.length > 0) {
        e.preventDefault();
        pushUndo();
        input.value = v.slice(0, start) + "\n" + indent + v.slice(input.selectionEnd);
        input.selectionStart = input.selectionEnd = start + 1 + indent.length;
        input.dispatchEvent(new Event("input"));
      }
    }
  });

  function insertTextAtCursor(txt) {
    pushUndo();
    const start = input.selectionStart || 0;
    const end = input.selectionEnd || 0;
    const v = input.value;
    input.value = v.slice(0, start) + txt + v.slice(end);
    input.selectionStart = input.selectionEnd = start + txt.length;
    input.dispatchEvent(new Event("input"));
  }

  function getCurrentToken() {
    const pos = input.selectionStart || 0;
    const before = input.value.slice(0, pos);
    const m = before.match(/([a-zA-Z_$<][a-zA-Z0-9_$-]*)$/);
    return m ? m[1] : "";
  }

  function maybeShowAutocomplete() {
    const tok = getCurrentToken();
    if (!tok || tok.length < 2) {
      acPopup.classList.add("hidden");
      return;
    }
    const pool = COMPLETIONS[currentLang] || COMPLETIONS.js;
    const matches = pool.filter((c) => c.label.toLowerCase().includes(tok.toLowerCase()));
    if (!matches.length) {
      acPopup.classList.add("hidden");
      return;
    }
    acPopup.innerHTML = "";
    matches.slice(0, 6).forEach((item, idx) => {
      const div = document.createElement("div");
      div.className = "ac-item" + (idx === 0 ? " selected" : "");
      div.innerHTML = `<span>${escapeHtml(item.label)}</span><span class="ac-kind">${item.kind}</span>`;
      div.onclick = () => {
        const pos = input.selectionStart || 0;
        const v = input.value;
        pushUndo();
        input.value = v.slice(0, pos - tok.length) + item.insert + v.slice(pos);
        input.selectionStart = input.selectionEnd = pos - tok.length + item.insert.length;
        acPopup.classList.add("hidden");
        input.dispatchEvent(new Event("input"));
        input.focus();
      };
      acPopup.appendChild(div);
    });
    acPopup.style.left = "64px";
    acPopup.style.bottom = "12px";
    acPopup.classList.remove("hidden");
  }

  window.NexaEditor = {
    setDocument(path, content, lang) {
      suppressNotify = true;
      currentPath = path || "";
      currentLang = (lang || "html").toLowerCase();
      undoStack = [content || ""];
      redoStack = [];
      input.value = content || "";
      render();
      suppressNotify = false;
    },
    setTheme(theme) {
      document.body.className = theme === "LIGHT" ? "theme-light" : "theme-obsidian";
    },
    setFontSize(px) {
      document.documentElement.style.setProperty("--font-size", px + "px");
      document.documentElement.style.setProperty("--line-height", Math.round(px * 1.54) + "px");
      render();
    },
    insertSnippet(snippet) {
      insertTextAtCursor(snippet);
      input.focus();
    },
    undo() {
      if (undoStack.length > 1) {
        redoStack.push(undoStack.pop());
        input.value = undoStack[undoStack.length - 1];
        render();
        if (window.NexaBridge) window.NexaBridge.onContentChanged(currentPath, input.value);
      }
    },
    redo() {
      if (redoStack.length > 0) {
        const next = redoStack.pop();
        undoStack.push(next);
        input.value = next;
        render();
        if (window.NexaBridge) window.NexaBridge.onContentChanged(currentPath, input.value);
      }
    },
    goToLine(lineNum) {
      const lines = input.value.split("\n");
      const target = Math.max(1, Math.min(lines.length, lineNum));
      let offset = 0;
      for (let i = 0; i < target - 1; i++) offset += lines[i].length + 1;
      input.focus();
      input.selectionStart = input.selectionEnd = offset;
      const lineHeight = parseFloat(getComputedStyle(document.documentElement).getPropertyValue("--line-height")) || 20;
      scroller.scrollTop = Math.max(0, (target - 3) * lineHeight);
      updateGutterAndLine();
    },
    setSearch(query) {
      searchTerm = query || "";
      render();
    },
    replaceAll(findStr, replaceStr) {
      if (!findStr) return 0;
      pushUndo();
      const parts = input.value.split(findStr);
      const count = parts.length - 1;
      input.value = parts.join(replaceStr);
      input.dispatchEvent(new Event("input"));
      return count;
    },
    toggleComment() {
      pushUndo();
      const start = input.selectionStart || 0;
      const v = input.value;
      const lineStart = v.lastIndexOf("\n", start - 1) + 1;
      const lineEndIdx = v.indexOf("\n", start);
      const lineEnd = lineEndIdx === -1 ? v.length : lineEndIdx;
      const line = v.slice(lineStart, lineEnd);
      const prefix = currentLang === "sql" ? "-- " : currentLang === "python" ? "# " : "// ";
      const updated = line.trimStart().startsWith(prefix.trim())
        ? line.replace(prefix, "")
        : prefix + line;
      input.value = v.slice(0, lineStart) + updated + v.slice(lineEnd);
      input.dispatchEvent(new Event("input"));
    },
    formatCode() {
      pushUndo();
      if (currentLang === "json") {
        try {
          input.value = JSON.stringify(JSON.parse(input.value), null, 2);
          input.dispatchEvent(new Event("input"));
          return true;
        } catch (e) {
          return false;
        }
      }
      const lines = input.value.split("\n");
      let depth = 0;
      const formatted = lines.map((raw) => {
        const t = raw.trim();
        if (!t) return "";
        if (/^[\}\]\)]/.test(t) || /^<\//.test(t)) depth = Math.max(0, depth - 1);
        const out = "  ".repeat(depth) + t;
        if (/[\{\[\(]\s*$/.test(t) || (/^<[a-zA-Z][^>]*>$/.test(t) && !/\/>$/.test(t) && !/<\/[a-zA-Z]/.test(t))) {
          depth++;
        }
        return out;
      }).join("\n");
      input.value = formatted;
      input.dispatchEvent(new Event("input"));
      return true;
    },
    triggerAutocomplete() {
      maybeShowAutocomplete();
    }
  };

  render();
})();
