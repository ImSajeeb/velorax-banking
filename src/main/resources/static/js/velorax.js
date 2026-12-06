const VeloraX = (() => {
    const TOKEN_KEY = 'velorax_access_token';
    const USER_KEY = 'velorax_user';
    const THEME_KEY = 'velorax_theme';

    // Initialize saved theme immediately
    (function initTheme() {
        const saved = localStorage.getItem(THEME_KEY) || 'light';
        document.documentElement.setAttribute('data-theme', saved);
    })();

    function toggleTheme() {
        const current = document.documentElement.getAttribute('data-theme') || 'light';
        const next = current === 'dark' ? 'light' : 'dark';
        document.documentElement.setAttribute('data-theme', next);
        localStorage.setItem(THEME_KEY, next);
        updateThemeLabel();
    }

    function updateThemeLabel() {
        const btn = document.getElementById('themeToggleBtn');
        if (!btn) return;
        const theme = document.documentElement.getAttribute('data-theme') || 'light';
        btn.textContent = theme === 'dark' ? '☀ Light' : '☾ Dark';
    }

    function saveSession(authData) {
        sessionStorage.setItem(TOKEN_KEY, authData.accessToken);
        sessionStorage.setItem(USER_KEY, JSON.stringify({
            userId: authData.userId,
            username: authData.username,
            roles: authData.roles || []
        }));
    }

    function getToken() {
        return sessionStorage.getItem(TOKEN_KEY);
    }

    function getUser() {
        try {
            const raw = sessionStorage.getItem(USER_KEY);
            return raw ? JSON.parse(raw) : { username: 'Guest', roles: [] };
        } catch {
            return { username: 'Guest', roles: [] };
        }
    }

    function isAdmin() {
        const user = getUser();
        return Array.isArray(user.roles) && user.roles.includes('ROLE_ADMIN');
    }

    function logout() {
        sessionStorage.removeItem(TOKEN_KEY);
        sessionStorage.removeItem(USER_KEY);
        window.location.href = '/login';
    }

    function requireAuth(expectedPortal = 'client') {
        const token = getToken();
        if (!token) {
            window.location.href = '/login';
            return false;
        }
        hydrateShell();
        if (expectedPortal === 'admin' && !isAdmin()) {
            const denied = document.getElementById('adminAccessDenied');
            if (denied) denied.classList.remove('hidden');
            return false;
        }
        return true;
    }

    function getPostLoginRoute() {
        return isAdmin() ? '/admin' : '/dashboard';
    }

    function hydrateShell() {
        updateThemeLabel();
        const user = getUser();
        const nameEl = document.getElementById('sidebarUsername');
        const rolesEl = document.getElementById('sidebarRoles');
        const avatarEl = document.getElementById('sidebarAvatar');
        if (nameEl) nameEl.textContent = user.username || 'User';
        if (rolesEl) rolesEl.textContent = (user.roles || []).map(r => r.replace('ROLE_', '')).join(' · ') || 'CUSTOMER';
        if (avatarEl && user.username) avatarEl.textContent = user.username.substring(0, 2).toUpperCase();

        if (isAdmin()) {
            document.querySelectorAll('.admin-only').forEach(el => el.classList.remove('hidden'));
        }
    }

    async function request(url, options = {}) {
        const { skipAuth = false, headers = {}, ...rest } = options;
        const mergedHeaders = {
            'Content-Type': 'application/json',
            ...headers
        };

        if (!skipAuth) {
            const token = getToken();
            if (token) {
                mergedHeaders['Authorization'] = 'Bearer ' + token;
            }
        }

        const response = await fetch(url, {
            ...rest,
            headers: mergedHeaders
        });

        if (response.status === 401 && !skipAuth) {
            logout();
            throw new Error('Session expired. Please sign in again.');
        }

        const contentType = response.headers.get('content-type') || '';
        const data = contentType.includes('application/json') ? await response.json() : null;

        if (!response.ok) {
            let msg = (data && data.message) ? data.message : ('Request failed (' + response.status + ')');
            if (data && data.validationErrors) {
                const details = Object.entries(data.validationErrors)
                    .map(([k, v]) => k + ': ' + v)
                    .join('; ');
                if (details) msg += ' — ' + details;
            }
            const err = new Error(msg);
            err.errorCode = data && data.errorCode ? data.errorCode : 'HTTP_' + response.status;
            err.status = response.status;
            throw err;
        }

        return data;
    }

    async function downloadFile(url, filename) {
        const token = getToken();
        const response = await fetch(url, {
            headers: token ? { 'Authorization': 'Bearer ' + token } : {}
        });
        if (response.status === 401) {
            logout();
            return;
        }
        if (!response.ok) {
            const contentType = response.headers.get('content-type') || '';
            let msg = 'Download failed (' + response.status + ')';
            if (contentType.includes('application/json')) {
                const errData = await response.json().catch(() => null);
                if (errData && errData.message) msg = errData.message;
            }
            throw new Error(msg);
        }
        const blob = await response.blob();
        const link = document.createElement('a');
        link.href = URL.createObjectURL(blob);
        link.download = filename;
        document.body.appendChild(link);
        link.click();
        link.remove();
        URL.revokeObjectURL(link.href);
    }

    async function inspectLedger(reference) {
        openModal('ledgerModal');
        document.getElementById('ledgerModalRef').textContent = reference;
        const body = document.getElementById('ledgerModalBody');
        body.innerHTML = '<div class="skeleton" style="width:100%;height:90px"></div>';

        try {
            const res = await request('/api/v1/ledger/transactions/' + encodeURIComponent(reference));
            const ledger = res.data;
            body.innerHTML = `
                <div class="recon-grid" style="margin-bottom:14px">
                    <div class="recon-box"><span>Total Out (Debit)</span><strong class="mono">${formatMoney(ledger.totalDebit)}</strong></div>
                    <div class="recon-box"><span>Total In (Credit)</span><strong class="mono">${formatMoney(ledger.totalCredit)}</strong></div>
                    <div class="recon-box"><span>Check</span><span class="badge ${ledger.balanced ? 'badge-active' : 'badge-frozen'}">${ledger.balanced ? 'BALANCED' : 'MISMATCH'}</span></div>
                </div>
                <table class="data-table">
                    <thead>
                        <tr><th>Account Code</th><th>Account Name</th><th>Entry</th><th class="num">Amount</th></tr>
                    </thead>
                    <tbody>
                        ${(ledger.entries || []).map(e => `
                            <tr>
                                <td class="mono">${esc(e.ledgerAccountCode)}</td>
                                <td>${esc(e.ledgerAccountName)}</td>
                                <td><span class="badge ${e.entryType === 'DEBIT' ? 'badge-warn' : 'badge-active'}">${e.entryType}</span></td>
                                <td class="num mono">${formatMoney(e.amount, e.currency)}</td>
                            </tr>
                        `).join('')}
                    </tbody>
                </table>
            `;
        } catch (err) {
            body.innerHTML = '<div class="alert alert-error">' + esc(err.message) + '</div>';
        }
    }

    function animateValue(el, target, isMoney = false, currency = 'BDT') {
        if (!el) return;
        const end = Number(target || 0);
        const duration = 420;
        const startTime = performance.now();
        function frame(now) {
            const progress = Math.min(1, (now - startTime) / duration);
            const eased = 1 - Math.pow(1 - progress, 3);
            const current = end * eased;
            el.textContent = isMoney ? formatMoney(current, currency) : Math.round(current).toLocaleString('en-US');
            if (progress < 1) {
                requestAnimationFrame(frame);
            } else {
                el.textContent = isMoney ? formatMoney(end, currency) : end.toLocaleString('en-US');
            }
        }
        requestAnimationFrame(frame);
    }

    function renderBarChart(containerId, items, primaryColor = '#2563eb') {
        const el = document.getElementById(containerId);
        if (!el) return;
        if (!items || items.length === 0) {
            el.innerHTML = '<div class="empty-state">No chart activity available yet.</div>';
            return;
        }
        const maxVal = Math.max(1, ...items.map(i => Math.max(Number(i.value || 0), Number(i.secondaryValue || 0))));
        const width = 520;
        const height = 165;
        const padBottom = 26;
        const chartH = height - padBottom - 10;
        const slotW = width / items.length;
        const hasSecondary = items.some(i => i.secondaryValue !== undefined);

        const bars = items.map((item, idx) => {
            const barW = hasSecondary
                ? Math.min(34, Math.max(8, slotW * 0.28))
                : Math.min(48, Math.max(10, slotW * 0.56));
            const gap = 4;
            const groupW = hasSecondary ? (barW * 2 + gap) : barW;
            const xBase = idx * slotW + (slotW - groupW) / 2;
            const h1 = Math.max(3, (Number(item.value || 0) / maxVal) * chartH);
            const y1 = height - padBottom - h1;

            let secondarySvg = '';
            if (hasSecondary) {
                const h2 = Math.max(3, (Number(item.secondaryValue || 0) / maxVal) * chartH);
                const y2 = height - padBottom - h2;
                secondarySvg = `<rect x="${xBase + barW + gap}" y="${y2}" width="${barW}" height="${h2}" rx="4" fill="#ef4444" opacity="0.88">
                    <title>${esc(item.label)} Outflow: ${formatMoney(item.secondaryValue)}</title>
                </rect>`;
            }

            return `
                <g>
                    <rect x="${xBase}" y="${y1}" width="${barW}" height="${h1}" rx="4" fill="${primaryColor}" opacity="0.92">
                        <title>${esc(item.label)}: ${formatMoney(item.value)}</title>
                    </rect>
                    ${secondarySvg}
                    <text x="${idx * slotW + slotW / 2}" y="${height - 6}" text-anchor="middle" fill="currentColor" font-size="10" opacity="0.7">${esc(item.label)}</text>
                </g>
            `;
        }).join('');

        el.innerHTML = `
            <svg viewBox="0 0 ${width} ${height}" class="svg-chart" style="color:var(--vx-muted)">
                <line x1="0" y1="${height - padBottom}" x2="${width}" y2="${height - padBottom}" stroke="var(--vx-border)" stroke-width="1"/>
                ${bars}
            </svg>
        `;
    }

    function openModal(id) {
        const el = document.getElementById(id);
        if (el) el.classList.remove('hidden');
    }

    function closeModal(id) {
        const el = document.getElementById(id);
        if (el) el.classList.add('hidden');
    }

    function toast(message, type = 'info') {
        const container = document.getElementById('toastContainer');
        if (!container) return;
        const item = document.createElement('div');
        item.className = 'toast toast-' + type;
        item.textContent = message;
        container.appendChild(item);
        setTimeout(() => item.remove(), 4500);
    }

    function formatMoney(val, currency = 'BDT') {
        const num = Number(val || 0);
        const symbol = currency === 'BDT' ? '৳ ' : (currency + ' ');
        return symbol + num.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
    }

    function formatDate(iso) {
        if (!iso) return '—';
        return new Date(iso).toISOString().replace('T', ' ').substring(0, 19);
    }

    function formatDateOnly(iso) {
        if (!iso) return '—';
        return new Date(iso).toISOString().substring(0, 10);
    }

    function esc(str) {
        if (str === null || str === undefined) return '';
        return String(str)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#39;');
    }

    async function copyText(text, label = 'Copied') {
        try {
            await navigator.clipboard.writeText(text);
            toast(label + ': ' + text, 'success');
        } catch {
            toast(label + ': ' + text, 'info');
        }
    }

    function customerStatusLabel(status) {
        if (status === 'INACTIVE') return 'Waiting Approval';
        if (status === 'ACTIVE') return 'Approved';
        if (status === 'SUSPENDED') return 'Suspended';
        return status || '—';
    }

    return {
        toggleTheme,
        saveSession,
        getToken,
        getUser,
        isAdmin,
        logout,
        requireAuth,
        getPostLoginRoute,
        request,
        downloadFile,
        inspectLedger,
        animateValue,
        renderBarChart,
        openModal,
        closeModal,
        toast,
        formatMoney,
        formatDate,
        formatDateOnly,
        esc,
        copyText,
        customerStatusLabel
    };
})();
