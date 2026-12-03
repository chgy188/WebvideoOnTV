// 页面播放器的全屏切换，两个内核共用：WebView 用 evaluateJavascript 直接跑，GeckoView 由扩展的 content.js 调用
// （应用发 {fullscreen:true}，它把结果回传）。入口：
//   tvBroPageFullscreen()        切换：页面已全屏则退出，否则找出播放器的全屏按钮（点不到就点右下角一带）
//   tvBroPageFullscreen('state') 只查状态：{"fullscreen":true|false,"url":…}，应用点完用它确认一下
//   tvBroPageFullscreen('restore') 把页面滚回原处（没进全屏时应用会叫它）
//   tvBroPageFullscreen('undo')   页面被一下点歪的点击带走了（跳到广告站等）就退回去，再滚回原处
// 切换返回的 JSON 字符串：
//   {"state":"exit"}                                页面本来就在全屏，已经退出（退出不需要用户手势）
//   {"state":"click","x":..,"y":..,"points":[…],"url":…} 要点的位置：points[0] 最靠谱，后面几个是备选，
//                                                   x、y 是可见区域宽高的 0..1（points 里的每一项都是）
//   {"state":"none"}                                页面没有视频，也没有一个像播放器的跨域框
// 页面只在用户手势里才允许进全屏，所以坐标交给应用，由应用用光标发真实的点击（PointerEmulator）。
// 全屏按钮在各家播放器里几乎都在控制条的最右边，于是：先按名字找（含 class/id/aria/title/data-tip），
// 再在视频的右下角找鼠标手型的控件，两样都没有就点右下角一带。播放器、控制条的高度和内边距各家不同，
// 只点一个点很容易点空，所以给出一串落点（应用点一下、看没全屏、再点下一个）。跨域的播放器里看不见控制条，
// 落点只能是估出来的，点空可能落在广告或页面上的链接上（页面就跳走了），所以应用每点一下都看一眼地址，
// 变了就 undo。
function tvBroPageFullscreen(mode) {
    var doc = document;
    if (mode === 'state') {
        return JSON.stringify({fullscreen: !!(doc.fullscreenElement || doc.webkitFullscreenElement), url: location.href});
    }
    // 没进全屏时把页面滚回原处：框的下边被屏幕切掉时，切换前会先把页面往上滚一点（见下面 pickFrame）
    if (mode === 'restore') {
        resetScroll();
        return JSON.stringify({state: 'restore'});
    }
    // 一下点击把页面带走了（广告、页面上的链接）：退回原来那一页
    if (mode === 'undo') {
        var moved = window.__tvBroFsStartUrl !== undefined && location.href !== window.__tvBroFsStartUrl;
        window.__tvBroFsStartUrl = undefined;
        resetScroll();
        if (moved) {
            try { history.back(); } catch (e) { /* 没有上一页，算了 */ }
        }
        return JSON.stringify({state: 'undo', back: moved});
    }
    function resetScroll() {
        if (window.__tvBroFsScrollFrom !== undefined) {
            try { window.scrollTo(0, window.__tvBroFsScrollFrom); } catch (e) { /* 页面不让滚，无所谓 */ }
        }
        window.__tvBroFsScrollFrom = undefined;
        window.__tvBroFsScrolledBy = 0;
        window.__tvBroFsScrollDone = false;
    }
    if (doc.fullscreenElement || doc.webkitFullscreenElement) {
        resetScroll();
        window.__tvBroFsStartUrl = undefined;
        var leave = doc.exitFullscreen || doc.webkitExitFullscreen;
        if (leave) leave.call(doc);
        return JSON.stringify({state: 'exit'});
    }
    // 记下这一轮开始时的地址：每一下点击之后应用都会看地址变没变（变了就是点歪了，见 undo）
    if (window.__tvBroFsStartUrl === undefined) window.__tvBroFsStartUrl = location.href;
    function rectOf(e) {
        var r = e.getBoundingClientRect();
        return {l: r.left, t: r.top, r: r.right, b: r.bottom, w: r.width, h: r.height};
    }
    function screenRect() {
        var vv = window.visualViewport;
        var l = vv ? vv.offsetLeft : 0;
        var t = vv ? vv.offsetTop : 0;
        return {l: l, t: t, r: l + (vv ? vv.width : window.innerWidth), b: t + (vv ? vv.height : window.innerHeight),
            w: vv ? vv.width : window.innerWidth, h: vv ? vv.height : window.innerHeight};
    }
    // 一个 0..1 的点，夹在可见区域内（别让点落到屏幕外的状态栏、应用按钮条上）
    function toPoint(x, y) {
        var s = screenRect();
        var fx = (x - s.l) / s.w;
        var fy = (y - s.t) / s.h;
        return {x: fx < 0.02 ? 0.02 : (fx > 0.98 ? 0.98 : fx),
                y: fy < 0.02 ? 0.02 : (fy > 0.98 ? 0.98 : fy)};
    }
    function pointsResult(list) {
        var points = [];
        for (var i = 0; i < list.length; i++) points.push(toPoint(list[i].x, list[i].y));
        return {state: 'click', x: points[0].x, y: points[0].y, points: points, url: location.href};
    }
    // 播放器的全部落点候选：控制条贴着播放器的下边，全屏键在控制条的最右边。各家的控制条高度、内边距和
    // 按钮大小都不一样（实测 Artplayer 的键心离播放器右下角约 10×20 像素，别家在 20~45 像素），差十几像素
    // 就点到空处，所以给出一小片「右下角网格」，离角越近的越先点。应用点一下、看没全屏、再点下一个。
    function cornerPoints(r) {
        var edges = [[10, 14], [22, 26], [38, 40], [58, 56]];
        var list = [];
        for (var i = 0; i < edges.length; i++) {
            for (var j = 0; j < edges.length; j++) {
                var dx = edges[i][0], dy = edges[j][1];
                if (dx > r.w * 0.5 || dy > r.h * 0.5) continue;
                list.push({x: r.r - dx, y: r.b - dy});
            }
        }
        list.sort(function (a, b) {
            return ((r.r - a.x) + (r.b - a.y) * 0.8) - ((r.r - b.x) + (r.b - b.y) * 0.8);
        });
        return list.slice(0, 8);
    }
    // 视频，和同源 iframe 里的视频，坐标换成顶层文档的坐标
    var videos = [];
    function collect(d, dx, dy) {
        var list = d.querySelectorAll('video');
        for (var i = 0; i < list.length; i++) {
            var v = list[i];
            var r = rectOf(v);
            if (r.w < 40 || r.h < 40) continue;
            if (v.videoWidth === 0 && v.readyState === 0) continue;
            videos.push({el: v, doc: d, dx: dx, dy: dy,
                rect: {l: r.l + dx, t: r.t + dy, r: r.r + dx, b: r.b + dy, w: r.w, h: r.h}});
        }
        var frames = d.querySelectorAll('iframe, frame');
        for (var j = 0; j < frames.length; j++) {
            var fr = frames[j];
            var frRect = rectOf(fr);
            var inner = null;
            try { inner = fr.contentWindow && fr.contentWindow.document; } catch (e) { inner = null; }
            if (inner) collect(inner, dx + frRect.l, dy + frRect.t);
        }
    }
    collect(doc, 0, 0);
    if (!videos.length) {
        // 播放器在别的域名的 iframe 里（影视站常见）：看不到里面，只能点这个框的右下角一带（控制条的惯常位置）。
        // 这样的播放器不一定是满屏的（16:9 的框常常只占屏幕中间一块），所以按面积挑，地址里有 player/vod/…
        // 的加权。
        function pickFrame() {
            var s = screenRect();
            var frames = doc.querySelectorAll('iframe, frame');
            var best = null, bestScore = 0;
            for (var f = 0; f < frames.length; f++) {
                var fr = frames[f];
                var r = rectOf(fr);
                if (r.w < s.w * 0.2 || r.h < s.h * 0.2) continue;
                var area = r.w * r.h;
                if (area < s.w * s.h * 0.12) continue;
                var src = (fr.getAttribute('src') || '').toLowerCase();
                var score = area * (/player|vod|play|embed|video|m3u8|api|iframe/.test(src) ? 3 : 1);
                if (score > bestScore) { bestScore = score; best = r; }
            }
            return best;
        }
        var best = pickFrame();
        if (!best) return JSON.stringify({state: 'none'});
        // 页面比屏幕高时，播放器的下边（连同整条控制条，包括全屏键）会在屏幕外，点哪儿都点不到：
        // 先把页面往上滚一点，把框的下边露出来。滚得有限（不超过半屏，且只滚没滚过的量），
        // 没进全屏时应用会叫 restore 滚回原处。
        var s1 = screenRect();
        var gap = best.b - s1.b;
        var scrolled = window.__tvBroFsScrolledBy || 0;
        if (gap > 16 && !window.__tvBroFsScrollDone && scrolled + gap + 10 <= s1.h * 0.55) {
            if (window.__tvBroFsScrollFrom === undefined) {
                window.__tvBroFsScrollFrom = window.scrollY || window.pageYOffset || 0;
            }
            var by = gap + 10;
            try { window.scrollBy(0, by); } catch (e) { /* 页面不让滚，算了 */ }
            window.__tvBroFsScrolledBy = scrolled + by;
            window.__tvBroFsScrollDone = true;
            best = pickFrame() || best;
        }
        var s2 = screenRect();
        var vis = {l: Math.max(best.l, s2.l), t: Math.max(best.t, s2.t),
            r: Math.min(best.r, s2.r), b: Math.min(best.b, s2.b),
            w: Math.min(best.r, s2.r) - Math.max(best.l, s2.l),
            h: Math.min(best.b, s2.b) - Math.max(best.t, s2.t)};
        if (vis.w < 60 || vis.h < 60) return JSON.stringify({state: 'none'});
        return JSON.stringify(pointsResult(cornerPoints(vis)));
    }
    // 正在播的那个，没有就在播过的里选面积最大的
    function pickVideo() {
        var playing = videos.filter(function (v) { return !v.el.paused && !v.el.ended; });
        var pick = playing.length ? playing : videos;
        var v = pick[0];
        for (var k = 1; k < pick.length; k++) {
            if (pick[k].rect.w * pick[k].rect.h > v.rect.w * v.rect.h) v = pick[k];
        }
        return v;
    }
    var video = pickVideo();
    // 视频（控制条贴着它的下边）比屏幕高时，下边连同控制条也在屏幕外，和控制条在跨域框里时一样：
    // 先把页面往上滚一点，然后把视频重新量一遍
    var sv = screenRect();
    var gapV = video.rect.b - sv.b;
    var scrolledV = window.__tvBroFsScrolledBy || 0;
    if (gapV > 16 && !window.__tvBroFsScrollDone && scrolledV + gapV + 10 <= sv.h * 0.55) {
        if (window.__tvBroFsScrollFrom === undefined) {
            window.__tvBroFsScrollFrom = window.scrollY || window.pageYOffset || 0;
        }
        var byV = gapV + 10;
        try { window.scrollBy(0, byV); } catch (e) { /* 页面不让滚，算了 */ }
        window.__tvBroFsScrolledBy = scrolledV + byV;
        window.__tvBroFsScrollDone = true;
        videos = [];
        collect(doc, 0, 0);
        if (!videos.length) return JSON.stringify({state: 'none'});
        video = pickVideo();
    }
    // 只算看得见的部分（视频比屏幕大时，控制条可能就在屏幕外）
    var s = screenRect();
    var region = {l: Math.max(video.rect.l, s.l), t: Math.max(video.rect.t, s.t),
        r: Math.min(video.rect.r, s.r), b: Math.min(video.rect.b, s.b),
        w: Math.min(video.rect.r, s.r) - Math.max(video.rect.l, s.l),
        h: Math.min(video.rect.b, s.b) - Math.max(video.rect.t, s.t)};
    if (region.w < 60 || region.h < 60) return JSON.stringify({state: 'none'});
    // 控制条可能是自动隐藏的：先给播放器一个 mousemove，很多播放器据此把控件唤出来
    try {
        var vr = rectOf(video.el);
        var opts = {bubbles: true, clientX: vr.l + vr.w / 2, clientY: vr.t + vr.h / 2};
        video.el.dispatchEvent(new MouseEvent('mousemove', opts));
        if (window.PointerEvent) video.el.dispatchEvent(new PointerEvent('pointermove', opts));
    } catch (e) { /* 页面不接受合成事件，无所谓 */ }
    // 播放器的容器：从视频往上找到第一个明显比视频大的祖先为止
    var container = video.el;
    for (var up = 0; up < 5; up++) {
        var parent = container.parentElement;
        if (!parent) break;
        var pr = rectOf(parent);
        if (pr.h > video.rect.h * 1.4 + 30) break;
        container = parent;
    }
    var NAMED = '[class*="fullscreen" i],[class*="full-screen" i],[class*="full_screen" i],[class*="quanping" i],' +
        '[aria-label*="fullscreen" i],[aria-label*="全屏"],[title*="fullscreen" i],[title*="全屏"]';
    // 这些是「网页全屏 / 宽屏 / 影院」一类的按钮，不是真全屏
    var WIDE = /web|wide|theater|theatre|cinema|网页|宽屏|影院|剧场|全屏播放|铺满屏幕/;
    // 名字里认准的：full 结尾的按钮（bpx-player-ctrl-full、vjs-fullscreen-control、jw-icon-fullscreen …）
    var FULL = /fullscreen|full-screen|full_screen|full|expand|maximize|quanping|全屏|放大/;
    function label(e) {
        var c = typeof e.className === 'string' ? e.className : '';
        return ((e.id || '') + ' ' + c + ' ' + (e.getAttribute('aria-label') || '') + ' ' +
            (e.getAttribute('title') || '') + ' ' + (e.getAttribute('data-title') || '') + ' ' +
            (e.getAttribute('data-tip') || '') + ' ' + (e.getAttribute('data-original-title') || '')).toLowerCase();
    }
    function centerOf(e, dx, dy) {
        var r = rectOf(e);
        return {x: r.l + r.w / 2 + dx, y: r.t + r.h / 2 + dy, w: r.w, h: r.h};
    }
    // 名字认得出来的按钮：整个画面里都算（少数播放器把它放在右上角），取最右、再最下
    var namedBest = null;
    function takeNamed(cx, cy) {
        if (cx < region.l - 8 || cx > region.r + 8) return;
        if (cy < region.t - 8 || cy > region.b + region.h * 0.25) return;
        if (namedBest && (cx < namedBest.x - 4 || (Math.abs(cx - namedBest.x) <= 4 && cy <= namedBest.y))) return;
        namedBest = {x: cx, y: cy};
    }
    var named = video.doc.querySelectorAll(NAMED);
    for (var n = 0; n < named.length; n++) {
        var ne = named[n];
        var lab = label(ne);
        if (WIDE.test(lab)) continue;
        if (!FULL.test(lab)) continue;
        var nc = centerOf(ne, video.dx, video.dy);
        if (nc.w < 8 || nc.h < 8 || nc.w > region.w * 0.5 || nc.h > region.h * 0.45) continue;
        takeNamed(nc.x, nc.y);
    }
    // 没名字：找控制条那一排里鼠标手型的小控件，最右边的就是全屏（各家都把全屏放最后）
    var genericBest = null;
    if (!namedBest) {
        var nodes = container.querySelectorAll('*');
        var limit = Math.min(nodes.length, 2000);
        var stripTop = region.b - Math.max(30, region.h * 0.22);
        for (var q = 0; q < limit; q++) {
            var el = nodes[q];
            if (el === video.el) continue;
            var r2 = rectOf(el);
            if (r2.w < 12 || r2.h < 12 || r2.w > 96 || r2.h > 96) continue;
            var cx2 = r2.l + r2.w / 2 + video.dx;
            var cy2 = r2.t + r2.h / 2 + video.dy;
            if (cx2 < region.l || cx2 > region.r + 4) continue;
            if (cy2 < stripTop || cy2 > region.b + region.h * 0.25) continue;
            var looks = el.tagName === 'BUTTON' || el.tagName === 'A';
            if (!looks) {
                var cls = typeof el.className === 'string' ? el.className.toLowerCase() : '';
                looks = /btn|button|ctrl|control|icon|toggle/.test(cls) ||
                    getComputedStyle(el).cursor === 'pointer';
            }
            if (!looks) continue;
            if (genericBest && (cx2 < genericBest.x - 4 ||
                (Math.abs(cx2 - genericBest.x) <= 4 && cy2 <= genericBest.y))) continue;
            genericBest = {x: cx2, y: cy2};
        }
    }
    var target = namedBest || genericBest;
    if (target) {
        // 按钮本身，再跟几个右下角的落点：按钮没认对（比如点中的是「网页全屏」）时还有一次机会
        return JSON.stringify(pointsResult([{x: target.x, y: target.y}].concat(cornerPoints(region))));
    }
    // 实在找不到就点右下角一带：那一下最多是把控制条唤出来，接着再点下一个落点
    return JSON.stringify(pointsResult(cornerPoints(region)));
}
