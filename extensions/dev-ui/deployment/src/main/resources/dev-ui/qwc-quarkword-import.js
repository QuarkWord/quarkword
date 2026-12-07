import { LitElement, html, css } from 'lit';
import { JsonRpc } from 'jsonrpc';
import { columnBodyRenderer } from '@vaadin/grid/lit.js';
import '@vaadin/grid';
import '@vaadin/button';
import '@vaadin/text-field';
import '@vaadin/integer-field';
import '@vaadin/checkbox';

/** A grid cell showing text that a narrow column may cut off, with the whole text as its tooltip. */
function full(text) {
    const value = text == null ? '' : String(text);
    return html`<span title="${value}">${value}</span>`;
}

function errorText(e) {
    if (e != null && e.error != null && e.error.message != null) {
        return e.error.message;
    }
    return String(e);
}

/**
 * The imports of a site: start one from a file on the server (under quarkword.import.allowed-directories) as a user
 * of the site, follow its progress, read its report and cancel it.
 */
export class QwcQuarkwordImport extends LitElement {

    jsonRpc = new JsonRpc(this);

    static styles = css`
        :host { display: flex; flex-direction: column; gap: 10px; padding: 0 10px 10px 10px; }
        .error { color: var(--lumo-error-text-color); }
        .none { color: var(--lumo-contrast-50pct); }
        .form { display: flex; flex-wrap: wrap; gap: 10px; align-items: baseline; }
        .path { min-width: 24em; flex: 1; }
        dl { display: grid; grid-template-columns: max-content auto; gap: 4px 16px; margin: 0; }
        dt { font-weight: bold; }
        dd { margin: 0; }
    `;

    static properties = {
        _site: { state: true },
        _jobs: { state: true },
        _selected: { state: true },
        _error: { state: true },
        _path: { state: true },
        _user: { state: true },
        _fetch: { state: true },
    };

    constructor() {
        super();
        this._site = 1;
        this._jobs = [];
        this._path = '';
        this._user = null;
        this._fetch = true;
    }

    connectedCallback() {
        super.connectedCallback();
        this._refresh();
        this._timer = setInterval(() => this._pollIfActive(), 2000);
    }

    disconnectedCallback() {
        clearInterval(this._timer);
        super.disconnectedCallback();
    }

    _active(job) {
        return job != null && (job.status === 'queued' || job.status === 'running');
    }

    _pollIfActive() {
        if ((this._jobs || []).some(job => this._active(job))) {
            this._refresh();
        }
    }

    _refresh() {
        this.jsonRpc.importJobs({ siteId: this._site, limit: 20 })
            .then(r => {
                this._jobs = r.result;
                if (this._selected != null) {
                    this._selected = this._jobs.find(job => job.id === this._selected.id) || null;
                }
            })
            .catch(e => { this._jobs = []; this._error = errorText(e); });
    }

    _start() {
        this._error = null;
        if (this._user == null || this._path === '') {
            this._error = 'Name a file on the server and the user who imports it.';
            return;
        }
        this.jsonRpc.startImport({
            siteId: this._site, path: this._path, userId: this._user, fetchAttachments: this._fetch })
            .then(r => { this._selected = r.result; this._refresh(); })
            .catch(e => { this._error = errorText(e); });
    }

    _cancel(job) {
        this._error = null;
        this.jsonRpc.cancelImport({ siteId: this._site, id: job.id })
            .then(r => { this._selected = r.result; this._refresh(); })
            .catch(e => { this._error = errorText(e); });
    }

    render() {
        return html`
            <div class="form">
                <vaadin-integer-field label="Site" min="1" .value="${String(this._site)}"
                    @change="${e => { this._site = Number(e.target.value) || 1; this._selected = null; this._refresh(); }}">
                </vaadin-integer-field>
                <vaadin-button theme="small" @click="${() => this._refresh()}">Refresh</vaadin-button>
            </div>
            <h3>New import</h3>
            <div class="form">
                <vaadin-text-field class="path" label="File on the server" .value="${this._path}"
                    @change="${e => { this._path = e.target.value; }}"></vaadin-text-field>
                <vaadin-integer-field label="As user id" min="1"
                    @change="${e => { this._user = e.target.value === '' ? null : Number(e.target.value); }}">
                </vaadin-integer-field>
                <vaadin-checkbox label="Download attachments" .checked="${this._fetch}"
                    @change="${e => { this._fetch = e.target.checked; }}"></vaadin-checkbox>
                <vaadin-button theme="primary small" @click="${() => this._start()}">Import</vaadin-button>
            </div>
            ${this._error == null ? '' : html`<div class="error">${this._error}</div>`}
            <h3>Imports</h3>
            <vaadin-grid .items="${this._jobs}" all-rows-visible theme="no-border">
                <vaadin-grid-column header="Id" auto-width ${columnBodyRenderer(j => html`${j.id}`, [])}></vaadin-grid-column>
                <vaadin-grid-column header="Status" auto-width ${columnBodyRenderer(j => html`${j.status}${j.cancelRequested ? ' (cancel asked)' : ''}`, [])}></vaadin-grid-column>
                <vaadin-grid-column header="Phase" auto-width ${columnBodyRenderer(j => html`${j.phase}`, [])}></vaadin-grid-column>
                <vaadin-grid-column header="Progress" auto-width ${columnBodyRenderer(j => html`${j.done} / ${j.total}`, [])}></vaadin-grid-column>
                <vaadin-grid-column header="Problems" auto-width ${columnBodyRenderer(j => html`${j.problems.length}`, [])}></vaadin-grid-column>
                <vaadin-grid-column header="Created" auto-width ${columnBodyRenderer(j => full(j.created), [])}></vaadin-grid-column>
                <vaadin-grid-column header="" auto-width ${columnBodyRenderer(j => html`
                    <vaadin-button theme="small tertiary" @click="${() => { this._selected = j; }}">Report</vaadin-button>
                    ${this._active(j) ? html`<vaadin-button theme="small error tertiary" @click="${() => this._cancel(j)}">Cancel</vaadin-button>` : ''}`, [])}>
                </vaadin-grid-column>
            </vaadin-grid>
            ${this._jobs.length === 0 ? html`<span class="none">No import on this site.</span>` : ''}
            ${this._selected == null ? '' : this._report(this._selected)}`;
    }

    _report(job) {
        return html`
            <h3>Import ${job.id}</h3>
            <dl>
                <dt>Status</dt><dd>${job.status}${job.cancelRequested ? ' (cancel asked)' : ''}</dd>
                <dt>Phase</dt><dd>${job.phase} (${job.done} / ${job.total})</dd>
                <dt>Created</dt><dd>${job.created}</dd>
                <dt>Finished</dt><dd>${job.finished == null ? html`<span class="none">not yet</span>` : job.finished}</dd>
                <dt>Counts</dt><dd>${this._map(job.counts)}</dd>
                <dt>Skipped</dt><dd>${this._map(job.skipped)}</dd>
            </dl>
            <h4>Authors</h4>
            <vaadin-grid .items="${job.authors}" all-rows-visible theme="no-border">
                <vaadin-grid-column header="Login" resizable ${columnBodyRenderer(a => full(a.login), [])}></vaadin-grid-column>
                <vaadin-grid-column header="User" auto-width ${columnBodyRenderer(a => a.user == null ? html`<span class="none">none</span>` : html`${a.user}`, [])}></vaadin-grid-column>
                <vaadin-grid-column header="Outcome" auto-width ${columnBodyRenderer(a => html`${a.outcome}`, [])}></vaadin-grid-column>
                <vaadin-grid-column header="Password imported" auto-width ${columnBodyRenderer(a => html`${a.passwordImported ? 'yes' : 'no'}`, [])}></vaadin-grid-column>
            </vaadin-grid>
            <h4>Problems</h4>
            <vaadin-grid .items="${job.problems}" all-rows-visible theme="no-border">
                <vaadin-grid-column header="Code" auto-width ${columnBodyRenderer(p => full(p.code), [])}></vaadin-grid-column>
                <vaadin-grid-column header="Line" auto-width ${columnBodyRenderer(p => html`${p.line < 0 ? '' : `${p.line}:${p.column}`}`, [])}></vaadin-grid-column>
                <vaadin-grid-column header="Item" resizable ${columnBodyRenderer(p => full(p.item), [])}></vaadin-grid-column>
                <vaadin-grid-column header="Message" resizable ${columnBodyRenderer(p => full(p.message), [])}></vaadin-grid-column>
            </vaadin-grid>`;
    }

    _map(values) {
        const entries = Object.entries(values || {});
        if (entries.length === 0) {
            return html`<span class="none">none</span>`;
        }
        return html`${entries.map(([key, value]) => `${key} ${value}`).join(', ')}`;
    }
}
customElements.define('qwc-quarkword-import', QwcQuarkwordImport);
