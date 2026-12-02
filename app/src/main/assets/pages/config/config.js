(function () {
    'use strict';
    var strings = document.body.dataset;
    var params = new URLSearchParams(location.hash.substring(1));
    var key = params.get('k') || sessionStorage.getItem('tvbroKey') || '';
    if (key) sessionStorage.setItem('tvbroKey', key);
    if (location.hash) history.replaceState(null, '', location.pathname);

    var list = document.getElementById('list');
    var empty = document.getElementById('empty');
    var status = document.getElementById('status');
    var saveButton = document.getElementById('save');
    var addButton = document.getElementById('add');
    var siteCount = 0;

    function show(text, kind) {
        status.textContent = text;
        status.className = 'status' + (kind ? ' ' + kind : '');
    }

    function errorText(response, body) {
        if (response.status === 403) return strings.badKey;
        try {
            var code = JSON.parse(body).error;
            if (code) return code;
        } catch (e) {}
        return strings.failed;
    }

    function addRow(site) {
        var box = document.createElement('div');
        box.className = 'site';
        box.dataset.id = site && site.id ? String(site.id) : '0';

        var name = document.createElement('input');
        name.type = 'text';
        name.autocomplete = 'off';
        name.maxLength = 200;
        name.placeholder = strings.nameHint || strings.nameHint;
        name.value = site && site.title || '';

        var url = document.createElement('input');
        url.type = 'text';
        url.autocomplete = 'off';
        url.autocapitalize = 'off';
        url.inputMode = 'url';
        url.maxLength = 2048;
        url.placeholder = strings.urlHint;
        url.value = site && site.url || '';

        var rowName = document.createElement('div');
        rowName.className = 'row';
        rowName.appendChild(name);
        var rowUrl = document.createElement('div');
        rowUrl.className = 'row';
        rowUrl.appendChild(url);
        box.appendChild(rowName);
        box.appendChild(rowUrl);
        list.appendChild(box);
        siteCount++;
        empty.hidden = true;
    }

    function load() {
        fetch('config/data', {
            method: 'GET',
            headers: { 'X-TVBro-Key': key }
        }).then(function (response) {
            return response.text().then(function (body) {
                if (!response.ok) throw new Error(errorText(response, body));
                var data = JSON.parse(body);
                var sites = data.sites || [];
                list.textContent = '';
                siteCount = 0;
                sites.forEach(addRow);
                empty.hidden = siteCount > 0;
            });
        }).catch(function (e) {
            show(e.message === strings.badKey ? strings.badKey : strings.offline, 'error');
        });
    }

    function normalUrl(value) {
        var url = value.trim();
        if (!url) return '';
        if (!/^[A-Za-z]+:\/\//.test(url)) url = 'https://' + url;
        return url;
    }

    addButton.addEventListener('click', function () {
        addRow(null);
        var boxes = list.querySelectorAll('.site');
        var last = boxes[boxes.length - 1];
        if (last) last.querySelector('input').focus();
    });

    saveButton.addEventListener('click', function () {
        var sites = [];
        var boxes = list.querySelectorAll('.site');
        for (var i = 0; i < boxes.length; i++) {
            var inputs = boxes[i].querySelectorAll('input');
            var title = inputs[0].value.trim();
            var url = normalUrl(inputs[1].value);
            if (!url) {
                show(strings.invalid, 'error');
                inputs[1].focus();
                return;
            }
            sites.push({ id: Number(boxes[i].dataset.id) || 0, title: title, url: url });
        }
        saveButton.disabled = true;
        addButton.disabled = true;
        show(strings.saving);
        fetch('config/data', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json', 'X-TVBro-Key': key },
            body: JSON.stringify({ sites: sites })
        }).then(function (response) {
            return response.text().then(function (body) {
                if (!response.ok) throw new Error(errorText(response, body));
                var data = JSON.parse(body);
                list.textContent = '';
                siteCount = 0;
                (data.sites || []).forEach(addRow);
                empty.hidden = siteCount > 0;
                show(strings.saved, 'ok');
            });
        }).catch(function (e) {
            show(e.message === strings.badKey ? strings.badKey : (e.message || strings.failed), 'error');
        }).then(function () {
            saveButton.disabled = false;
            addButton.disabled = false;
        });
    });

    load();
})();
