import { Component, ElementRef, OnInit, inject, signal, viewChild } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { TranslocoPipe } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { PersonRow, TeamView } from '../../core/api/models';
import { AuthService } from '../../core/auth/auth.service';
import { ToastService } from '../../core/notify/toast.service';

/** Mandatory assignments and recommendations (FD §2.4, AT04): Manager for direct reports, Training for all. */
@Component({
  selector: 'klx-assignments',
  imports: [ReactiveFormsModule, TranslocoPipe],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'assignments.title' | transloco }}</h1>
        <p>{{ 'assignments.subtitle.' + auth.role() | transloco }}</p>
      </div>
    </div>

    <div class="stack">
      @if (auth.role() === 'TRAINING' || auth.role() === 'MANAGER') {
        <section class="card" aria-labelledby="assign-title">
          <h2 id="assign-title">{{ 'assignments.mandatory' | transloco }}</h2>
          <form class="form" [formGroup]="form" (ngSubmit)="assign()" novalidate>
            <div class="form-grid">
              <div class="field">
                <label for="a-course">{{ 'catalogue.course' | transloco }} *</label>
                <input id="a-course" class="input" formControlName="courseId" placeholder="C00001" [attr.aria-invalid]="inv('courseId')" />
                @if (inv('courseId')) { <span class="error">⚠ {{ 'validation.required' | transloco }}</span> }
              </div>
              <div class="field">
                <label for="a-target">{{ 'assignments.targetDate' | transloco }} *</label>
                <input id="a-target" class="input" type="date" formControlName="targetDate" [attr.aria-invalid]="inv('targetDate')" />
                @if (inv('targetDate')) { <span class="error">⚠ {{ 'validation.required' | transloco }}</span> }
              </div>
            </div>
            <fieldset>
              <legend>{{ 'assignments.scope' | transloco }}</legend>
              <div class="form-grid">
                <div class="field">
                  <label for="a-bu">{{ 'profile.bu' | transloco }}</label>
                  <input id="a-bu" class="input" formControlName="businessUnit" />
                </div>
                <div class="field">
                  <label for="a-team">{{ 'assignments.team' | transloco }}</label>
                  <input id="a-team" class="input" formControlName="team" />
                </div>
                <div class="field">
                  <label for="a-role">{{ 'assignments.role' | transloco }}</label>
                  <input id="a-role" class="input" formControlName="role" />
                </div>
                <div class="field">
                  <label for="a-ids">{{ 'assignments.employeeIds' | transloco }}</label>
                  <textarea id="a-ids" class="textarea" formControlName="employeeIds" rows="2"
                            aria-describedby="ids-hint" placeholder="279, 1875, 30"></textarea>
                  <span id="ids-hint" class="hint">{{ 'assignments.idsHint' | transloco }}</span>
                </div>
              </div>
            </fieldset>
            <div class="row row--end">
              <button type="submit" class="btn btn--primary" [disabled]="busy()">{{ 'assignments.assign' | transloco }}</button>
            </div>
          </form>
          @if (result()) {
            <div class="alert alert--info top-gap" role="status">
              <p>{{ 'assignments.result' | transloco: { created: result()!.created, skipped: result()!.skippedExisting } }}</p>
            </div>
          }
        </section>
      }

      @if (auth.role() === 'MANAGER') {
        <section class="card" aria-labelledby="rec-title">
          <h2 id="rec-title">{{ 'assignments.recommend' | transloco }}</h2>
          <form class="form" [formGroup]="recForm" (ngSubmit)="recommend()" novalidate>
            <div class="form-grid">
              <div class="field">
                <label for="r-course">{{ 'catalogue.course' | transloco }} *</label>
                <input id="r-course" class="input" formControlName="courseId" [attr.aria-invalid]="recForm.controls.courseId.invalid && recForm.controls.courseId.touched" />
              </div>
            </div>
            <fieldset class="people">
              <legend>{{ 'assignments.selectPeople' | transloco }}</legend>
              @for (m of team(); track m.id) {
                <label class="field--inline"><input type="checkbox" class="checkbox" [checked]="picked().has(m.id)" (change)="toggle(m.id)" /> {{ m.name }}</label>
              }
            </fieldset>
            <div class="row row--end">
              <button type="submit" class="btn btn--primary" [disabled]="picked().size === 0 || recForm.invalid">{{ 'assignments.recommend' | transloco }}</button>
            </div>
          </form>
        </section>
      }
    </div>
  `,
  styles: `
    .top-gap { margin-top: var(--space-4); }
    .people { max-height: 300px; overflow: auto; border: 1px solid var(--color-border-subtle); border-radius: var(--radius-md); padding: var(--space-3); display: grid; gap: var(--space-1); }
  `,
})
export class Assignments implements OnInit {
  private readonly api = inject(ApiService);
  private readonly toasts = inject(ToastService);
  protected readonly auth = inject(AuthService);
  protected readonly busy = signal(false);
  protected readonly result = signal<{ created: number; skippedExisting: number } | null>(null);
  protected readonly team = signal<PersonRow[]>([]);
  protected readonly picked = signal(new Set<number>());

  protected readonly form = new FormGroup({
    courseId: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    targetDate: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    businessUnit: new FormControl('', { nonNullable: true }),
    team: new FormControl('', { nonNullable: true }),
    role: new FormControl('', { nonNullable: true }),
    employeeIds: new FormControl('', { nonNullable: true }),
  });

  protected readonly recForm = new FormGroup({
    courseId: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  });

  async ngOnInit(): Promise<void> {
    if (this.auth.role() === 'MANAGER') {
      try {
        this.team.set((await this.api.get<TeamView>('/team')).members);
      } catch { /* Team list optional */ }
    }
  }

  protected inv(name: keyof typeof this.form.controls): boolean {
    const c = this.form.controls[name];
    return c.invalid && c.touched;
  }

  protected toggle(id: number): void {
    const next = new Set(this.picked());
    next.has(id) ? next.delete(id) : next.add(id);
    this.picked.set(next);
  }

  protected async assign(): Promise<void> {
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    this.busy.set(true);
    const v = this.form.getRawValue();
    const ids = v.employeeIds ? v.employeeIds.split(/[,;\s]+/).map(Number).filter(Boolean) : undefined;
    try {
      const r = await this.api.post<{ created: number; skippedExisting: number }>('/assignments/mandatory', {
        courseId: v.courseId, targetDate: v.targetDate, employeeIds: ids?.length ? ids : undefined,
        businessUnit: v.businessUnit || undefined, team: v.team || undefined, role: v.role || undefined,
      });
      this.result.set(r);
      this.toasts.success('assignments.assigned', r);
    } catch (e) { this.toasts.error(e); } finally { this.busy.set(false); }
  }

  protected async recommend(): Promise<void> {
    try {
      const r = await this.api.post<{ created: number }>('/assignments/recommendations', {
        courseId: this.recForm.value.courseId, employeeIds: [...this.picked()],
      });
      this.toasts.success('catalogue.recommended', { count: r.created });
    } catch (e) { this.toasts.error(e); }
  }
}
