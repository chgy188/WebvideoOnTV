var searchEngineUrlMap = {
        "google": "https://www.google.com/search?q=[query]",
        "bing": "https://www.bing.com/search?q=[query]",
        "yahoo": "https://search.yahoo.com/search?p=[query]",
        "ddg": "https://duckduckgo.com/?q=[query]",
        "yandex": "https://yandex.com/search/?text=[query]",
        "startpage": "https://www.startpage.com/sp/search?query=[query]",
        //the app sends the address it searches with (with the partner ID of Qwant) when the engine is chosen
        "qwant": "https://www.qwant.com/?q=[query]&t=web",
        "custom": ""
    };
var recommendationsToDisplay = [];

//GeckoView shows this page as a page of TV Bro's extension, which talks to the app through the extension
//messaging (WebView adds TVBro to the page itself)
if (!window.TVBro && typeof browser !== "undefined" && browser.runtime && browser.runtime.connectNative) {
    var appPort = browser.runtime.connectNative("tvbro");
    var postToApp = function (action, data) {
        appPort.postMessage({ action: action, data: data });
    };
    window.TVBro = {
        startVoiceSearch: function () { postToApp("startVoiceSearch"); },
        setSearchEngine: function (engine, customSearchEngineURL) {
            postToApp("setSearchEngine", { engine: engine, customSearchEngineURL: customSearchEngineURL });
        },
        onEditBookmark: function (index) { postToApp("onEditBookmark", index); },
        onHomePageLoaded: function (searchBarX, searchBarY) {
            postToApp("onHomePageLoaded", { searchBarX: searchBarX, searchBarY: searchBarY });
        },
        requestFavicon: function (url) { postToApp("requestFavicon", url); }
    };
    appPort.onMessage.addListener(function (message) {
        switch (message.action) {
            case "renderLinks":
                //an empty array may come as null
                renderLinks(message.data.mode, message.data.links || []);
                break;
            case "applySearchEngine":
                applySearchEngine(message.data.engine, message.data.url);
                break;
            case "hideVoiceSearchUI":
                hideVoiceSearchUI();
                break;
            case "favicon":
                onFaviconLoaded(message.data.url, message.data.data);
                break;
        }
    });
}
var homePageLinksMode = "RECOMMENDATIONS";

function onIcoLoadError(element) {
    //icons of links may go away from the sites: the app looks for the current icon of the site, once
    var pageUrl = element.dataset.pageUrl;
    element.dataset.pageUrl = "";
    if (pageUrl && window.hasOwnProperty( "TVBro" )) {
        if (TVBro.requestFavicon) {
            //GeckoView: the app sends the icon to onFaviconLoaded
            element.dataset.faviconRequest = pageUrl;
            TVBro.requestFavicon(pageUrl);
        } else {
            //WebView
            try {
                element.src = "favicon://" + new URL(pageUrl).host;
                return;
            } catch (e) {
                console.log("Invalid URL: " + pageUrl);
            }
        }
    }
    setIcon(element, "ic_not_available.svg", "no-icon");
}

/** The icon of a tile and its kind: "" for the icon of a link, "no-icon" for the picture of none, "add" for an
 * empty place of a bookmark (the page styles them for its theme) */
function setIcon(element, src, kind) {
    element.src = src;
    element.classList.toggle("no-icon", kind === "no-icon");
    element.classList.toggle("add", kind === "add");
}

var PAGE_SIZE = 6;
var currentPage = 0;
var totalPages = 1;
/** Every link the app sent: the page shows the six of them of the current page */
var linksToShow = [];
/** Page with the "add" tile: only the bookmarks grid has it, at the free place after the last one */
function isBookmarkGrid() {
    return homePageLinksMode === "BOOKMARKS" && window.hasOwnProperty("TVBro");
}

/** The link of a place of the whole grid (not only of the page shown) */
function linkOfSlot(slot) {
    if (isBookmarkGrid()) {
        return linksToShow.find(function (c) { return c.order === slot; }) || null;
    }
    return linksToShow[slot] || null;
}

function countPages() {
    if (isBookmarkGrid()) {
        var maxOrder = -1;
        linksToShow.forEach(function (c) {
            if (typeof c.order === "number" && c.order > maxOrder) maxOrder = c.order;
        });
        //the free place after the last bookmark holds the "add" tile
        return Math.max(1, Math.ceil((maxOrder + 2) / PAGE_SIZE));
    }
    return Math.max(1, Math.ceil(linksToShow.length / PAGE_SIZE));
}

function onSuggestionClicked(slot) {
    var bookmark = linkOfSlot(slot);
    if (!bookmark) {
        //an empty place of the bookmarks grid: a click adds a bookmark there
        if (isBookmarkGrid() && TVBro.onEditBookmark) TVBro.onEditBookmark(slot);
        return;
    }
    var url = bookmark.dest_url ? bookmark.dest_url : bookmark.url;
    window.location.href = url;
}

function flipPage(delta) {
    var next = currentPage + delta;
    if (next < 0 || next >= totalPages) return;
    currentPage = next;
    paintPage();
    console.log("Home page: page " + (currentPage + 1) + " of " + totalPages);
}

function loadRecommendations() {
    return [
        {"title": "Wikipedia - the free encyclopedia", "url":"https://www.wikipedia.org", "favicon": "https://ru.wikipedia.org/static/apple-touch/wikipedia.png"},
        {"title": "Reddit - Dive into anything", "url":"https://www.reddit.com", "favicon": "https://www.redditstatic.com/desktop2x/img/favicon/apple-icon-120x120.png"},
        {"title": "My Tuner", "url":"https://mytuner-radio.com/", "favicon": "https://static2.mytuner.mobi/static/icons/apple-touch-icon-120x120-precomposed.png"},
        {"title": "Instagram", "url":"https://www.instagram.com"},
        {"title": "IMDb", "url":"https://www.imdb.com/", "favicon": "https://m.media-amazon.com/images/G/01/imdb/images-ANDW73HA/favicon_iPhone_retina_180x180._CB1582158069_UX60_.png"},
        {"title": "eBay", "url":"https://www.ebay.com/", "favicon": "https://www.ebay.com/apple-touch-icon.png"},
        {"title": "Itch.io", "url":"https://itch.io/games/input-gamepad/platform-web", "favicon": "https://itch.io/static/images/itchio-square-144.png"},
        {"title": "BBC News", "url":"https://www.bbc.com/news", "favicon": "https://www.bbc.com/apple-touch-icon-120x120-precomposed.png"}
    ];
}

function renderLinks(mode, linksArray) {
    //both parameters are optional
    console.log("Rendering links: mode=" + mode + ", linksArray=" + JSON.stringify(linksArray));
    homePageLinksMode = mode ? mode : "RECOMMENDATIONS";
    linksToShow = (linksArray ? linksArray : loadRecommendations()).slice();

    linksToShow.map(function (c) {
        if (!c.favicon) {
            var urlStr = c.url;
            try {
                var url = new URL(urlStr);
                if (window.hasOwnProperty("TVBro") && !TVBro.requestFavicon) {
                    //WebView serves the icon the app has for the site
                    c.favicon = "favicon://" + url.host;
                } else {
                    //GeckoView asks the app (onIcoLoadError) when the site has no such icon
                    c.favicon = url.origin + "/favicon.ico";
                }
            } catch (e) {
                console.log("Invalid URL: " + urlStr);
            }
        }
        return c;
    });

    currentPage = 0;
    totalPages = countPages();
    paintPage();
}

/** Draws the six tiles of [currentPage] */
function paintPage() {
    for (var i = 0; i < PAGE_SIZE; i++) {
        var tile = document.getElementById("sugg" + i);
        if (!tile) continue;
        var slot = currentPage * PAGE_SIZE + i;
        var link = linkOfSlot(slot);

        var titleElement = tile.getElementsByClassName("sugg-title")[0];
        var descriptionElement = tile.getElementsByClassName("sugg-desk")[0];
        var icon = tile.getElementsByClassName("sugg-ico")[0];
        var moreElement = tile.getElementsByClassName("more")[0];
        //an answer to an earlier request would be for another link
        icon.dataset.faviconRequest = "";
        if (link) {
            //the icon of the app is the last resort, not tried again
            icon.dataset.pageUrl = link.favicon && link.favicon.indexOf("favicon://") === 0 ? "" : link.url;
            setIcon(icon, link.favicon, "");
            //titles come from the pages: text, not markup
            titleElement.textContent = link.title;
            descriptionElement.textContent = link.description ? link.description : link.url;
            if (moreElement) moreElement.style.display = isBookmarkGrid() ? "block" : "none";
        } else {
            icon.dataset.pageUrl = "";
            if (isBookmarkGrid()) {
                setIcon(icon, "ic_add.svg", "add");
            } else {
                setIcon(icon, "ic_not_available.svg", "no-icon");
            }
            titleElement.textContent = "\u00a0";
            descriptionElement.textContent = "\u00a0";
            if (moreElement) moreElement.style.display = "none";
        }
        titleElement.classList.toggle("empty", !link);
        descriptionElement.classList.toggle("empty", !link);
    }

    var indicator = document.getElementById("pageIndicator");
    if (indicator) indicator.textContent = (currentPage + 1) + " / " + totalPages;
    var prevArrow = document.getElementById("pagePrev");
    var nextArrow = document.getElementById("pageNext");
    if (prevArrow) prevArrow.classList.toggle("disabled", currentPage <= 0);
    if (nextArrow) nextArrow.classList.toggle("disabled", currentPage >= totalPages - 1);
}

function onSearchEngineDropDownClick() {
    document.getElementById("search-engines-list").classList.toggle("active");
}

function promptCustomSearchEngineUrl() {
    var engine = localStorage.getItem("search-engine");
    var searchEngineUrl = localStorage.getItem("search-engine-url");
    searchEngineUrl = searchEngineUrl ? searchEngineUrl : searchEngineUrlMap[engine];

    return prompt("Enter search engine URL (with [query] as placeholder)", searchEngineUrl);
}

function applySearchEngine(engine, searchEngineUrl, notifyTVBro) {
    document.getElementById("search-engines-list").classList.remove("active");

    searchEngineUrl = searchEngineUrl ? searchEngineUrl : searchEngineUrlMap[engine];

    localStorage.setItem("search-engine", engine);
    localStorage.setItem("search-engine-url", searchEngineUrl);

    var iconUrl = "";
    if (engine == "custom") {
        var urlOrigin = new URL(searchEngineUrl.replace("[query]", "")).origin;
        iconUrl = "https://t2.gstatic.com/faviconV2?client=SOCIAL&type=FAVICON&fallback_opts=TYPE,SIZE,URL&size=120&url=" + urlOrigin;
    } else {
        iconUrl = "favicons/" + engine + ".png";
    }
    document.getElementsByClassName("default_option")[0].style.backgroundImage = "url('" + iconUrl + "')";    

    if (window.hasOwnProperty( "TVBro" ) && notifyTVBro) {
        TVBro.setSearchEngine(engine, searchEngineUrl ? searchEngineUrl : searchEngineUrlMap[engine]);
    }
}

function performSearch(text) {
    var searchEngineUrl = localStorage.getItem('search-engine-url') ? localStorage.getItem('search-engine-url') : searchEngineUrlMap['google'];
    var url = searchEngineUrl.replace("[query]", encodeURIComponent(text));
    window.open(url, "_self");
}

//callback called from TVBro/GeckoView
function onFaviconLoaded(url, data) {
    var icons = document.getElementsByClassName("sugg-ico");
    for (var i = 0; i < icons.length; i++) {
        if (icons[i].dataset.faviconRequest === url) {
            icons[i].dataset.faviconRequest = "";
            setIcon(icons[i], data, "");
        }
    }
}

function hideVoiceSearchUI() {
    document.getElementsByClassName("mic")[0].style.display = "none";
    document.getElementsByClassName("lenz")[0].style.display = "block";
}

//initialization

var searchEngine = localStorage.getItem('search-engine') ? localStorage.getItem('search-engine') : "google";
var searchEngineUrl = localStorage.getItem('search-engine-url') ? localStorage.getItem('search-engine-url') : searchEngineUrlMap[searchEngine];

//the page has no inline handlers: TV Bro also shows it as a page of its GeckoView extension,
//where only scripts from files run
for (var i = 0; i < PAGE_SIZE; i++) {
    (function (index) {
        var tile = document.getElementById("sugg" + index);
        if (!tile) return;
        tile.addEventListener("click", function (e) {
            var slot = currentPage * PAGE_SIZE + index;
            //the menu of a tile does not open the link
            if (e.target && e.target.className && String(e.target.className).indexOf("more") === 0) {
                if (isBookmarkGrid() && TVBro.onEditBookmark) TVBro.onEditBookmark(slot);
                e.stopPropagation();
                return;
            }
            onSuggestionClicked(slot);
        });
        tile.getElementsByClassName("sugg-ico")[0].addEventListener("error", function (e) {
            onIcoLoadError(e.target);
        });
    })(i);
}
(function () {
    var prevArrow = document.getElementById("pagePrev");
    var nextArrow = document.getElementById("pageNext");
    if (prevArrow) prevArrow.addEventListener("click", function () { flipPage(-1); });
    if (nextArrow) nextArrow.addEventListener("click", function () { flipPage(1); });
    //the screen edges turn the page: the cursor reaches them before the tiles
    var left = document.getElementById("edgeLeft");
    var right = document.getElementById("edgeRight");
    if (left) left.addEventListener("mouseenter", function () { flipPage(-1); });
    if (right) right.addEventListener("mouseenter", function () { flipPage(1); });
})();
document.getElementsByClassName("default_option")[0].addEventListener("click", onSearchEngineDropDownClick);
var engineItems = document.querySelectorAll("#search-engines-list li");
for (var j = 0; j < engineItems.length; j++) {
    engineItems[j].addEventListener("click", function (e) {
        var engine = e.currentTarget.getAttribute("data-engine");
        applySearchEngine(engine, engine == "custom" ? promptCustomSearchEngineUrl() : null, true);
    });
}

document.getElementById("search-input").addEventListener("keydown", function(e) {
    if (e.keyCode == 13) {
        performSearch(document.getElementById("search-input").value);
    }
});

document.getElementsByClassName("search_action_container")[0].onclick = function() {
    if (document.getElementsByClassName("mic")[0].style.display == "none") {
        performSearch(document.getElementById("search-input").value);
    } else {
        if (window.hasOwnProperty( "TVBro" )) {
            TVBro.startVoiceSearch();
        }
    }
};

//there are three modes this page can run in:
//1. Running inside ordinary web page - TVBro variable is not installed - no bookmarks, no voice search
//2. Running inside TVBro WebView - TVBro variable is installed
//3. Running inside TVBro GeckoView - TVBro variable is installed

if (window.hasOwnProperty( "TVBro" )) {
    console.log("Running inside TVBro");
    //the center of the search bar in device pixels of the page view: the browser may put its cursor there
    var searchBar = document.getElementById("search-input").getBoundingClientRect();
    var ratio = window.devicePixelRatio || 1;
    TVBro.onHomePageLoaded(Math.round((searchBar.left + searchBar.width / 2) * ratio),
        Math.round((searchBar.top + searchBar.height / 2) * ratio));
} else {
    hideVoiceSearchUI();
    applySearchEngine(searchEngine, searchEngineUrl, false);
    renderLinks();
}

