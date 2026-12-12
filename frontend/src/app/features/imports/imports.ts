import { Component, OnInit, inject, signal } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { DiagnosticSummary, ImportBatch, ImportResult } from '../../core/api/models';
import { ToastService } from '../../core/notify/toast.service';
import { DayPipe, NumPipe } from '../../shared/format/format.pipes';

/** Provider data import (FD §2.14/§2.15, AT14/AT15): Training uploads CSV/XLSX, sees batches and diagnostics. */
@Component({
  selector: 'klx-imports',
  imports: [TranslocoPipe, DayPipe, NumPipe],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'imports.title' | transloco }}</h1>
        <p>{{ 'imports.subtitle' | transloco }}</p>
      </div>
    </div>

    <div class="stack">
      <section class="card" aria-labelledby="upload-title">
        <h2 id="upload-title">{{ 'imports.upload' | transloco }}</h2>
        <form class="form" (submit)="$event.preventDefault(); upload()">
          <div class="field">
            <label for="imp-file">{{ 'imports.file' | transloco }}</label>
            <input id="imp-file" class="input" type="file" accept=".csv,.xlsx" (change)="file.set($any($event.target).files?.[0] ?? null)" />
            <span class="hint">{{ 'imports.fileHint' | transloco }}</span>
          </div>
          <div class="row row--end">
            <button type="submit" class="btn btn--primary" [disabled]="!file() || uploading()">{{ 'imports.import' | transloco }}</button>
          </div>
        </form>
        @if (lastResult(); as r) {
          <div class="alert alert--info top-gap" role="status">
            <p>{{ 'imports.result' | transloco: { created: r.created, duplicates: r.duplicates, unresolved: r.unresolved, rejected: r.rejected, missing: r.missingHours } }}</p>
          </div>
        }
      </section>

      <section class="card" aria-labelledby="batches-title">
        <h2 id="batches-title">{{ 'imports.batches' | transloco }}</h2>
        <div class="table-wrap">
          <table class="data data--stack">
            <thead><tr>
              <th scope="col">#</th>
              <th scope="col">{{ 'imports.provider' | transloco }}</th>
              <th scope="col">{{ 'imports.fileName' | transloco }}</th>
              <th scope="col">{{ 'imports.importedAt' | transloco }}</th>
              <th scope="col" class="num">{{ 'imports.read' | transloco }}</th>
              <th scope="col" class="num">{{ 'imports.new' | transloco }}</th>
              <th scope="col" class="num">{{ 'imports.duplicate' | transloco }}</th>
              <th scope="col" class="num">{{ 'imports.unresolved' | transloco }}</th>
            </tr></thead>
            <tbody>
              @for (b of batches(); track b.id) {
                <tr>
                  <td>{{ b.id }}</td>
                  <td [attr.data-label]="'imports.provider' | transloco">{{ b.provider }}</td>
                  <td [attr.data-label]="'imports.fileName' | transloco">{{ b.file_name }}</td>
                  <td [attr.data-label]="'imports.importedAt' | transloco">{{ b.imported_at | day }}</td>
                  <td class="num">{{ b.rows_read | num }}</td>
                  <td class="num">{{ b.rows_new | num }}</td>
                  <td class="num">{{ b.rows_duplicate | num }}</td>
                  <td class="num">{{ b.rows_unresolved | num }}</td>
                </tr>
              } @empty {
                <tr><td colspan="8" class="empty">{{ 'imports.noBatches' | transloco }}</td></tr>
              }
            </tbody>
          </table>
        </div>
      </section>

      <section class="card" aria-labelledby="diag-title">
        <h2 id="diag-title">{{ 'imports.diagnostics' | transloco }}</h2>
        <div class="table-wrap">
          <table class="data">
            <thead><tr>
              <th scope="col">{{ 'imports.sourceFile' | transloco }}</th>
              <th scope="col">{{ 'imports.severity' | transloco }}</th>
              <th scope="col">{{ 'imports.code' | transloco }}</th>
              <th scope="col" class="num">{{ 'common.count' | transloco }}</th>
            </tr></thead>
            <tbody>
              @for (d of diagnostics(); track d.source_file + d.code) {
                <tr>
                  <td>{{ d.source_file }}</td>
                  <td><span class="tag">{{ d.severity }}</span></td>
                  <td>{{ d.code }}</td>
                  <td class="num">{{ d.count | num }}</td>
                </tr>
              } @empty {
                <tr><td colspan="4" class="empty">{{ 'common.none' | transloco }}</td></tr>
              }
            </tbody>
          </table>
        </div>
      </section>
    </div>
  `,
  styles: `.top-gap { margin-top: var(--space-4); }`,
})
export class Imports implements OnInit {
  private readonly api = inject(ApiService);
  private readonly toasts = inject(ToastService);
  protected readonly file = signal<File | null>(null);
  protected readonly uploading = signal(false);
  protected readonly lastResult = signal<ImportResult | null>(null);
  protected readonly batches = signal<ImportBatch[]>([]);
  protected readonly diagnostics = signal<DiagnosticSummary[]>([]);

  async ngOnInit(): Promise<void> {
    await Promise.all([this.loadBatches(), this.loadDiagnostics()]);
  }

  private async loadBatches(): Promise<void> {
    try { this.batches.set(await this.api.get<ImportBatch[]>('/imports')); } catch { /* ok */ }
  }

  private async loadDiagnostics(): Promise<void> {
    try { this.diagnostics.set(await this.api.get<DiagnosticSummary[]>('/imports/diagnostics/summary')); } catch { /* ok */ }
  }

  protected async upload(): Promise<void> {
    const f = this.file();
    if (!f) return;
    this.uploading.set(true);
    try {
      const r = await this.api.upload<ImportResult>('/imports/provider', f);
      this.lastResult.set(r);
      this.toasts.success('imports.imported');
      await Promise.all([this.loadBatches(), this.loadDiagnostics()]);
    } catch (e) { this.toasts.error(e); } finally { this.uploading.set(false); }
  }
}
