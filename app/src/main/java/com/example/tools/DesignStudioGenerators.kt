package com.example.tools

data class DesignBlockPreset(
    val id: String,
    val title: String,
    val category: String,
    val htmlSnippet: String,
    val cssSnippet: String
)

object DesignStudioGenerators {

    val blockPresets: List<DesignBlockPreset> = listOf(
        DesignBlockPreset(
            id = "hero_obsidian",
            title = "Obsidian Hero Banner",
            category = "Landing",
            htmlSnippet = """<section class="nx-hero">
  <span class="nx-pill">NEW RELEASE</span>
  <h1>Ship Faster From Mobile</h1>
  <p>Precision developer tooling engineered for speed and clarity.</p>
  <a href="#start" class="nx-btn">Get Started</a>
</section>""",
            cssSnippet = """.nx-hero { padding: 48px 24px; background: #10151d; border: 1px solid #283344; border-radius: 18px; color: #f5f7fa; }
.nx-pill { font-size: 11px; color: #ff7a18; letter-spacing: 0.12em; font-weight: 700; }
.nx-btn { display: inline-block; margin-top: 16px; background: #ff7a18; color: #080b10; padding: 12px 20px; border-radius: 10px; font-weight: 700; text-decoration: none; }"""
        ),
        DesignBlockPreset(
            id = "glass_nav",
            title = "Sticky Glass Navbar",
            category = "Navigation",
            htmlSnippet = """<header class="nx-nav">
  <strong>NEXA</strong>
  <nav><a href="#features">Features</a><a href="#pricing">Pricing</a></nav>
</header>""",
            cssSnippet = """.nx-nav { display: flex; justify-content: space-between; align-items: center; padding: 14px 20px; background: rgba(16,21,29,0.8); backdrop-filter: blur(12px); border-bottom: 1px solid #283344; }
.nx-nav a { color: #aeb8c5; margin-left: 16px; text-decoration: none; font-size: 14px; }"""
        ),
        DesignBlockPreset(
            id = "contact_form",
            title = "PHP-Ready Contact Form",
            category = "Forms",
            htmlSnippet = """<form class="nx-form" method="POST" action="submit.php">
  <label>Name <input type="text" name="name" required /></label>
  <label>Email <input type="email" name="email" required /></label>
  <button type="submit">Send Message</button>
</form>""",
            cssSnippet = """.nx-form { display: grid; gap: 12px; background: #151c26; padding: 20px; border-radius: 14px; border: 1px solid #283344; }
.nx-form input { width: 100%; margin-top: 6px; padding: 10px; border-radius: 8px; border: 1px solid #283344; background: #080b10; color: #f5f7fa; }
.nx-form button { background: #ff7a18; color: #080b10; border: none; padding: 12px; border-radius: 10px; font-weight: 700; }"""
        ),
        DesignBlockPreset(
            id = "kpi_grid",
            title = "Responsive Dashboard Grid",
            category = "Dashboard",
            htmlSnippet = """<div class="nx-grid">
  <div class="nx-stat"><span>Requests</span><strong>24.8K</strong></div>
  <div class="nx-stat"><span>Uptime</span><strong>99.98%</strong></div>
  <div class="nx-stat"><span>Latency</span><strong>18 ms</strong></div>
</div>""",
            cssSnippet = """.nx-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(140px, 1fr)); gap: 12px; }
.nx-stat { background: #151c26; border: 1px solid #283344; border-radius: 14px; padding: 16px; }
.nx-stat span { display: block; font-size: 12px; color: #8c98a8; }
.nx-stat strong { font-size: 22px; color: #20c997; }"""
        )
    )

    val svgIcons: List<Pair<String, String>> = listOf(
        "Bolt Spark" to """<svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="#ff7a18" stroke-width="2"><path d="M13 2L3 14h9l-1 8 10-12h-9l1-8z"/></svg>""",
        "Code Brackets" to """<svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="#aeb8c5" stroke-width="2"><polyline points="16 18 22 12 16 6"/><polyline points="8 6 2 12 8 18"/></svg>""",
        "Shield Check" to """<svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="#20c997" stroke-width="2"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/><path d="m9 12 2 2 4-4"/></svg>"""
    )

    fun generateGradientCss(startHex: String, endHex: String, angleDeg: Int): String =
        "background: linear-gradient(${angleDeg}deg, $startHex 0%, $endHex 100%);"

    fun generateButtonCss(bgHex: String, textHex: String, radiusPx: Int): String =
        """.nx-custom-btn {
  background: $bgHex;
  color: $textHex;
  border: none;
  border-radius: ${radiusPx}px;
  padding: 12px 22px;
  font-weight: 600;
  cursor: pointer;
  transition: transform 0.15s ease, opacity 0.15s ease;
}
.nx-custom-btn:active { transform: scale(0.97); }"""

    fun generateKeyframesCss(name: String, durationMs: Int): String =
        """@keyframes $name {
  from { opacity: 0; transform: translateY(10px); }
  to { opacity: 1; transform: translateY(0); }
}
.animate-$name { animation: $name ${durationMs}ms cubic-bezier(0.22, 1, 0.36, 1) forwards; }"""
}
