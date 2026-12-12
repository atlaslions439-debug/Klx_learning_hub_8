import { Component, OnInit, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { TranslocoPipe } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { Certification } from '../../core/api/models';
import { AuthService } from '../../core/auth/auth.service';
import { ToastService } from '../../core/notify/toast.service';
import { DayPipe, EurPipe } from '../../shared/format/format.pipes';
import { StatusBadge } from '../../shared/ui/status-badge';

/** Certifications (FD §2.8, AT08): Employee registers (with optional renewal link); Training validates. */
@Component({
  selector: 'klx-certifications',
  imports: [ReactiveFormsModule, TranslocoPipe, DayPipe, EurPipe, StatusBadge],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'cert.title' | transloco }}</h1>
        <p>{{ (auth.role() === 'TRAINING' ? 'cert.subtitleTraining' : 'cert.subtitleEmployee') | transloco }}</p>
      </div>
    </div>

    <div class="stack">
      @if (auth.role() === 'EMPLOYEE') {
        <section class="card" aria-labelledby="reg-title">
          <h2 id="reg-title">{{ 'cert.register' | transloco }}</h2>
          <form class="form" [formGroup]="form" (ngSubmit)="register()" novalidate>
            <div class="form-grid">
              <div class="field">
                <label for="ce-name">{{ 'cert.name' | transloco }} *</label>
                <input id="ce-name" class="input" formControlName="name" [attr.aria-invalid]="invalid('name')" />
                @if (invalid('name')) { <span class="error">⚠ {{ 'validation.required' | transloco }}</span> }
              </div>
              <div class="field">
                <label for="ce-issuer">{{ 'cert.issuer' | transloco }} *</label>
                <input id="ce-issuer" class="input" formControlName="issuer" [attr.aria-invalid]="invalid('issuer')" />
                @if (invalid('issuer')) { <span class="error">⚠ {{ 'validation.required' | transloco }}</span> }
              </div>
              <div class="field">
                <label for="ce-obt">{{ 'cert.obtained' | transloco }} *</label>
                <input id="ce-obt" class="input" type="date" formControlName="obtainedDate" [attr.aria-invalid]="invalid('obtainedDate')" />
                @if (invalid('obtainedDate')) { <span class="error">⚠ {{ 'validation.required' | transloco }}</span> }
              </div>
              <div class="field">
                <label for="ce-exp">{{ 'cert.expiry' | transloco }}</label>
                <input id="ce-exp" class="input" type="date" formControlName="expiryDate" />
              </div>
              <div class="field">
                <label for="ce-evid">{{ 'cert.evidence' | transloco }} *</label>
                <input id="ce-evid" class="input" formControlName="evidenceReference" [attr.aria-invalid]="invalid('evidenceReference')" aria-describedby="ce-evid-hint" />
                <span id="ce-evid-hint" class="hint">{{ 'cert.evidenceHint' | transloco }}</span>
              </div>
              <div class="field">
                <label for="ce-cost">{{ 'cert.cost' | transloco }} (EUR)</label>
                <input id="ce-cost" class="input" type="number" min="0" step="0.01" formControlName="costEur" aria-describedby="ce-cost-hint" />
                <span id="ce-cost-hint" class="hint">{{ 'cert.costHint' | transloco }}</span>
              </div>
              <div class="field">
                <label for="ce-repl">{{ 'cert.renews' | transloco }}</label>
                <select id="ce-repl" class="select" formControlName="replacesId">
                  <option value="">{{ 'common.none' | transloco }}</option>
                  @for (c of list(); track c.id) { <option [value]="c.id">{{ c.name }} ({{ c.id }})</option> }
                </select>
              </div>
              <div class="field field--inline">
                <input id="ce-rel" type="checkbox" class="checkbox" formControlName="roleRelevant" />
                <label for="ce-rel">{{ 'cert.relevant' | transloco }}</label>
              </div>
            </div>
            <div class="row row--end"><button type="submit" class="btn btn--primary">{{ 'cert.registerSubmit' | transloco }}</button></div>
          </form>
        </section>
      }

      <section class="card" aria-labelledby="list-title">
        <div class="card__header">
          <h2 id="list-title">{{ (auth.role() === 'TRAINING' ? 'cert.queue' : 'cert.mine') | transloco }}</h2>
          @if (auth.role() === 'TRAINING') {
            <div class="field field--inline">
              <label for="ce-state">{{ 'cert.validation' | transloco }}</label>
              <select id="ce-state" class="select" (change)="state.set($any($event.target).value); load()">
                <option value="PENDING">{{ 'status.PENDING' | transloco }}</option>
                <option value="VALIDATED">{{ 'status.VALIDATED' | transloco }}</option>
                <option value="REJECTED">{{ 'status.REJECTED' | transloco }}</option>
                <option value="">{{ 'common.all' | transloco }}</option>
              </select>
            </div>
          }
        </div>
        <div class="table-wrap">
          <table class="data data--stack">
            <thead><tr>
              <th scope="col">{{ 'cert.name' | transloco }}</th>
              @if (auth.role() === 'TRAINING') { <th scope="col">{{ 'common.name' | transloco }}</th> }
              <th scope="col">{{ 'cert.obtained' | transloco }}</th>
              <th scope="col">{{ 'cert.expiry' | transloco }}</th>
              <th scope="col">{{ 'cert.validation' | transloco }}</th>
              <th scope="col">{{ 'cert.renewal' | transloco }}</th>
              <th scope="col" class="num">{{ 'cert.cost' | transloco }}</th>
              @if (auth.role() === 'TRAINING') { <th scope="col"><span class="visually-hidden">{{ 'common.actions' | transloco }}</span></th> }
            </tr></thead>
            <tbody>
              @for (c of list(); track c.id) {
                <tr>
                  <td [attr.data-label]="'cert.name' | transloco">{{ c.name }} <span class="muted">({{ c.id }} · {{ c.issuer }})</span>
                    <div class="muted small">{{ 'cert.evidence' | transloco }}: {{ c.evidenceReference }} · {{ (c.roleRelevant ? 'cert.relevantYes' : 'cert.relevantNo') | transloco }}</div></td>
                  @if (auth.role() === 'TRAINING') { <td [attr.data-label]="'common.name' | transloco">{{ c.employeeName }}</td> }
                  <td [attr.data-label]="'cert.obtained' | transloco">{{ c.obtainedDate | day }}</td>
                  <td [attr.data-label]="'cert.expiry' | transloco">{{ c.expiryDate | day }}</td>
                  <td [attr.data-label]="'cert.validation' | transloco"><klx-status [value]="c.validationState" />
                    @if (c.validatedAt) { <div class="muted small">{{ c.validatedAt | day }}</div> }</td>
                  <td [attr.data-label]="'cert.renewal' | transloco" class="small">
                    @if (c.replacesId) { {{ 'cert.replaces' | transloco: { id: c.replacesId } }} }
                    @if (c.replacedById) { {{ 'cert.replacedBy' | transloco: { id: c.replacedById } }} }
                  </td>
                  <td [attr.data-label]="'cert.cost' | transloco" class="num">{{ c.costEur | eur }}</td>
                  @if (auth.role() === 'TRAINING') {
                    <td>
                      @if (c.validationState === 'PENDING') {
                        <div class="row">
                          <button type="button" class="btn btn--small btn--primary" (click)="validate(c, true)">{{ 'cert.validate' | transloco }}<span class="visually-hidden"> {{ c.id }}</span></button>
                          <button type="button" class="btn btn--small btn--danger" (click)="validate(c, false)">{{ 'requests.reject' | transloco }}<span class="visually-hidden"> {{ c.id }}</span></button>
                        </div>
                      }
                    </td>
                  }
                </tr>
              } @empty {
                <tr><td colspan="8" class="empty">{{ 'common.none' | transloco }}</td></tr>
              }
            </tbody>
          </table>
        </div>
      </section>
    </div>
  `,
})
export class Certifications implements OnInit {
  private readonly api = inject(ApiService);
  private readonly toasts = inject(ToastService);
  protected readonly auth = inject(AuthService);
  protected readonly list = signal<Certification[]>([]);
  protected readonly state = signal('PENDING');

  protected readonly form = new FormGroup({
    name: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(200)] }),
    issuer: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(200)] }),
    obtainedDate: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    expiryDate: new FormControl('', { nonNullable: true }),
    roleRelevant: new FormControl(true, { nonNullable: true }),
    evidenceReference: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(500)] }),
    costEur: new FormControl<number | null>(0, { validators: [Validators.min(0)] }),
    replacesId: new FormControl('', { nonNullable: true }),
  });

  ngOnInit(): void {
    if (this.auth.role() === 'EMPLOYEE') {
      this.state.set('');
    }
    void this.load();
  }

  protected invalid(name: keyof typeof this.form.controls): boolean {
    const c = this.form.controls[name];
    return c.invalid && c.touched;
  }

  protected async load(): Promise<void> {
    try {
      this.list.set(await this.api.get<Certification[]>('/certifications', { state: this.state() }));
    } catch (e) {
      this.toasts.error(e);
    }
  }

  protected async register(): Promise<void> {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      (document.querySelector('form [aria-invalid="true"]') as HTMLElement | null)?.focus();
      return;
    }
    const v = this.form.getRawValue();
    try {
      await this.api.post('/certifications', {
        ...v, expiryDate: v.expiryDate || null, replacesId: v.replacesId || null,
      });
      this.toasts.success((v.costEur ?? 0) > 0 ? 'cert.registeredPaid' : 'cert.registered');
      this.form.reset({ name: '', issuer: '', obtainedDate: '', expiryDate: '', roleRelevant: true, evidenceReference: '', costEur: 0, replacesId: '' });
      await this.load();
    } catch (e) {
      this.toasts.error(e);
    }
  }

  protected async validate(c: Certification, valid: boolean): Promise<void> {
    try {
      await this.api.post(`/certifications/${c.id}/validation`, { valid });
      this.toasts.success(valid ? 'cert.validated' : 'cert.rejected', { id: c.id });
      await this.load();
    } catch (e) {
      this.toasts.error(e);
    }
  }
}
