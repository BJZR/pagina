package dev.pagina.html.web

/** JavaScript y CSS que Página inyecta en la página. Todo es opcional y local. */
object PageScripts {

    val BASE_JS = """
        (function(){
          if (window.__paginaBase) return;
          window.__paginaBase = true;
          function send(level, message){
            try { if (window.Pagina && Pagina.log) Pagina.log(level, String(message).slice(0, 900)); } catch(e){}
          }
          window.addEventListener('error', function(event){
            var target = event.target;
            if (target && target !== window && (target.src || target.href)) {
              send('resource', (target.tagName || '?').toLowerCase() + ' · ' + (target.src || target.href));
            } else {
              send('error', (event.message || 'Error') + (event.filename ? ' @ ' + event.filename + ':' + (event.lineno || 0) : ''));
            }
          }, true);
          window.addEventListener('unhandledrejection', function(event){
            var reason = event.reason;
            send('error', 'Promesa rechazada: ' + (reason && reason.message ? reason.message : reason));
          });
          if (window.console) {
            ['error','warn'].forEach(function(level){
              var original = console[level];
              console[level] = function(){
                try {
                  var parts = Array.prototype.map.call(arguments, function(arg){
                    if (arg instanceof Error) return arg.message;
                    try { return typeof arg === 'object' ? JSON.stringify(arg) : String(arg); } catch(e) { return String(arg); }
                  });
                  send(level, parts.join(' '));
                } catch(e){}
                return original.apply(console, arguments);
              };
            });
          }
          document.addEventListener('click', function(event){
            var link = event.target && event.target.closest ? event.target.closest('a') : null;
            if (link && link.target === '_blank') link.target = '_self';
          }, true);
        })();
    """.trimIndent()

    val DETECT_JS = """
        (function(){
          try {
            var media = !!(window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches);
            var element = document.body || document.documentElement;
            var background = getComputedStyle(element).backgroundColor || '';
            var match = background.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)(?:,\s*([\d.]+))?/);
            var light = true;
            if (match) {
              var alpha = (match[4] === undefined) ? 1 : parseFloat(match[4]);
              if (alpha > 0.05) {
                var luminance = (0.2126 * parseInt(match[1],10) + 0.7152 * parseInt(match[2],10) + 0.0722 * parseInt(match[3],10)) / 255;
                light = luminance > 0.45;
              }
            }
            return JSON.stringify({ media: media, light: light });
          } catch (e) {
            return '{}';
          }
        })();
    """.trimIndent()

    fun darkApply(enabled: Boolean): String = """
        (function(){
          var existing = document.getElementById('__pagina_dark');
          if (!${enabled.toString()}) { if (existing) existing.remove(); return 'off'; }
          if (existing) return 'on';
          var style = document.createElement('style');
          style.id = '__pagina_dark';
          style.textContent = 'html{filter:invert(1) hue-rotate(180deg)!important;background:#0b0c0e!important}'
            + 'img,video,picture,canvas,iframe,svg,object,embed,[style*="background-image"]{filter:invert(1) hue-rotate(180deg)!important}'
            + '::selection{background:#3659e8!important;color:#fff!important}';
          (document.head || document.documentElement).appendChild(style);
          return 'on';
        })();
    """.trimIndent()

    fun reader(dark: Boolean): String = READER_JS.replace("%DARK%", dark.toString())

    private const val READER_JS = """
        (function(){
          try {
            if (document.documentElement.classList.contains('__pagina_reading')) {
              return JSON.stringify({ok:true, already:true});
            }
            var forced = document.getElementById('__pagina_dark');
            if (forced) forced.remove();
            var candidates = document.querySelectorAll('article, main, [role="main"], .post, .article, .entry-content, .content, #content, section, div');
            var best = null, bestScore = 0;
            for (var i = 0; i < candidates.length; i++) {
              var element = candidates[i];
              var paragraphs = element.querySelectorAll('p');
              if (!paragraphs.length) continue;
              var length = 0;
              for (var j = 0; j < paragraphs.length; j++) length += (paragraphs[j].innerText || '').length;
              var links = 0;
              var anchors = element.querySelectorAll('a');
              for (var k = 0; k < anchors.length; k++) links += (anchors[k].innerText || '').length;
              var score = length - links * 0.8 + paragraphs.length * 18;
              if (element === document.body) score *= 0.4;
              if (score > bestScore) { bestScore = score; best = element; }
            }
            if (!best || bestScore < 140) best = document.body;
            var heading = document.querySelector('h1');
            var title = ((heading && heading.innerText) || document.title || '').trim();
            var clone = best.cloneNode(true);
            var junk = clone.querySelectorAll('script,style,nav,aside,footer,header,form,button,input,select,textarea,iframe,noscript,svg,.ad,[class*="share"],[class*="cookie"],[class*="banner"],[class*="sidebar"]');
            for (var j2 = 0; j2 < junk.length; j2++) if (junk[j2].parentNode) junk[j2].parentNode.removeChild(junk[j2]);
            var images = clone.querySelectorAll('img');
            for (var i2 = 0; i2 < images.length; i2++) {
              var image = images[i2];
              var lazy = image.getAttribute('data-src') || image.getAttribute('data-original') || image.getAttribute('data-lazy-src');
              if (lazy && !image.getAttribute('src')) image.setAttribute('src', lazy);
            }
            var dark = %DARK%;
            var wrap = document.createElement('article');
            wrap.className = '__pg_reader';
            var h = document.createElement('h1');
            h.textContent = title;
            wrap.appendChild(h);
            var content = document.createElement('div');
            content.innerHTML = clone.innerHTML;
            wrap.appendChild(content);
            var style = document.createElement('style');
            style.id = '__pg_reader_style';
            style.textContent =
              'html.__pagina_reading,html.__pagina_reading body{background:' + (dark ? '#0e1014' : '#fbfaf7') + '!important;color:' + (dark ? '#e6e8ec' : '#16181c') + '!important}'
              + 'html.__pagina_reading body{margin:0;padding:38px 22px 90px;display:block!important;min-height:100%}'
              + '.__pg_reader{max-width:700px;margin:0 auto;font:18px/1.72 Georgia,"Times New Roman",serif}'
              + '.__pg_reader h1{font:700 30px/1.22 -apple-system,system-ui,sans-serif;letter-spacing:-.02em;margin:0 0 26px}'
              + '.__pg_reader h2,.__pg_reader h3{font-family:-apple-system,system-ui,sans-serif;line-height:1.3;margin:1.6em 0 .5em}'
              + '.__pg_reader p{margin:0 0 1.05em}'
              + '.__pg_reader img{max-width:100%;height:auto;border-radius:10px}'
              + '.__pg_reader a{color:' + (dark ? '#8fa8ff' : '#3659e8') + ';text-decoration:none;border-bottom:1px solid rgba(110,140,255,.35)}'
              + '.__pg_reader pre{overflow:auto;background:' + (dark ? '#171a20' : '#f0efe9') + ';padding:14px;border-radius:10px;font-size:14px}'
              + '.__pg_reader blockquote{border-left:3px solid ' + (dark ? '#333842' : '#d8d5ca') + ';margin:1.2em 0;padding:.1em 1em;color:' + (dark ? '#9aa1ab' : '#5b5f66') + '}'
              + '.__pg_reader figure{margin:1.4em 0}'
              + '.__pg_reader table{max-width:100%;overflow:auto;display:block;border-collapse:collapse}'
              + '.__pg_reader td,.__pg_reader th{border:1px solid ' + (dark ? '#333842' : '#e0ded5') + ';padding:6px 9px}';
            (document.head || document.documentElement).appendChild(style);
            document.body.replaceChildren(wrap);
            document.documentElement.classList.add('__pagina_reading');
            window.scrollTo(0, 0);
            return JSON.stringify({ ok:true, title:title, chars:(best.innerText || '').length });
          } catch (error) {
            return JSON.stringify({ ok:false, error:String(error) });
          }
        })();
    """

    /** Deja la página en modo "impresión/lectura" sin depender de APIs externas. */
    val PRINT_CSS = """
        @media print {
          body { background: #fff !important; }
        }
    """
}
