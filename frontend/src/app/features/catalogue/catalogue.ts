import { Component, ElementRef, OnInit, inject, signal, viewChild } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { TranslocoPipe } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { Course, Page, PersonRow, TeamView } from '../../core/api/models';
import { AuthService } from '../../core/auth/auth.service';
import { ToastService } from '../../core/notify/toast.service';
import { EurPipe, HoursPipe } from '../../shared/format/format.pipes';

type DialogMode = 'edit' | 'create' | 'request' | 'recommend' | 'deactivate';

/** Training catalogue (FD §2.10, AT10, AT01, AT09): browse for all; enrol/request for Employee; manage for Training. */
@Component({
  selector: 'klx-catalogue',
  imports: [ReactiveFormsModule, TranslocoPipe, EurPipe, HoursPipe],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'catalogue.title' | transloco }}</h1>
        <p>{{ 'catalogue.subtitle' | transloco }}</p>
      </div>
      @if (role() === 'TRAINING') {
        <button type="button" class="btn btn--primary" (click)="openCreate()">{{ 'catalogue.create' | transloco }}</button>
      }
    </div>

    <form class="filters card" role="search" (submit)="$event.preventDefault(); page.set(0); load()">
      <div class="field">
        <label for="c-q">{{ 'common.search' | transloco }}</label>
        <input id="c-q" class="input" type="search" [value]="q()" (input)="q.set($any($event.target).value)" />
      </div>
      <div class="field">
        <label for="c-cat">{{ 'catalogue.category' | transloco }}</label>
        <select id="c-cat" class="select" (change)="category.set($any($event.target).value)">
          <option value="">{{ 'common.all' | transloco }}</option>
          @for (c of categories(); track c) { <option [value]="c">{{ c }}</option> }
        </select>
      </div>
      <div class="field">
        <label for="c-prov">{{ 'catalogue.provider' | transloco }}</label>
        <select id="c-prov" class="select" (change)="provider.set($any($event.target).value)">
          <option value="">{{ 'common.all' | transloco }}</option>
          @for (p of providers(); track p) { <option [value]="p">{{ p }}</option> }
        </select>
      </div>
      <div class="field">
        <label for="c-cost">{{ 'catalogue.cost' | transloco }}</label>
        <select id="c-cost" class="select" (change)="free.set($any($event.target).value)">
          <option value="">{{ 'common.all' | transloco }}</option>
          <option value="true">{{ 'catalogue.free' | transloco }}</option>
          <option value="false">{{ 'catalogue.paid' | transloco }}</option>
        </select>
      </div>
      @if (role() === 'TRAINING') {
        <div class="field">
          <label for="c-act">{{ 'common.status' | transloco }}</label>
          <select id="c-act" class="select" (change)="active.set($any($event.target).value)">
            <option value="">{{ 'common.all' | transloco }}</option>
            <option value="true">{{ 'catalogue.active' | transloco }}</option>
            <option value="false">{{ 'catalogue.inactive' | transloco }}</option>
          </select>
        </div>
      }
      <button type="submit" class="btn btn--primary">{{ 'common.apply' | transloco }}</button>
    </form>

    @if (data(); as d) {
      <section class="card" [attr.aria-busy]="loading()">
        <p class="visually-hidden" aria-live="polite">{{ 'common.results' | transloco: { count: d.total } }}</p>
        <div class="table-wrap">
          <table class="data data--stack">
            <caption class="visually-hidden">{{ 'catalogue.title' | transloco }}</caption>
            <thead><tr>
              <th scope="col">{{ 'catalogue.course' | transloco }}</th>
              <th scope="col">{{ 'catalogue.provider' | transloco }}</th>
              <th scope="col" class="num">{{ 'catalogue.duration' | transloco }}</th>
              <th scope="col" class="num">{{ 'catalogue.cost' | transloco }}</th>
              <th scope="col">{{ 'common.status' | transloco }}</th>
              <th scope="col"><span class="visually-hidden">{{ 'common.actions' | transloco }}</span></th>
            </tr></thead>
            <tbody>
              @for (c of d.items; track c.courseId) {
                <tr>
                  <td [attr.data-label]="'catalogue.course' | transloco">
                    <strong>{{ c.title }}</strong> <span class="muted">({{ c.courseId }})</span>
                    <div class="muted small">{{ c.category ?? '—' }}</div>
                  </td>
                  <td [attr.data-label]="'catalogue.provider' | transloco">{{ c.provider }}</td>
                  <td [attr.data-label]="'catalogue.duration' | transloco" class="num">{{ c.durationHours | hours }}</td>
                  <td [attr.data-label]="'catalogue.cost' | transloco" class="num">{{ c.costEur | eur }}</td>
                  <td [attr.data-label]="'common.status' | transloco">
                    <span class="tag">{{ (c.active ? 'catalogue.active' : 'catalogue.inactive') | transloco }}</span>
                  </td>
                  <td class="actions">
                    @if (c.externalUrl) {
                      <a class="btn btn--tertiary btn--small" [href]="c.externalUrl" target="_blank" rel="noopener noreferrer">
                        {{ 'catalogue.open' | transloco }}<span class="visually-hidden"> {{ c.title }} ({{ 'common.newTab' | transloco }})</span></a>
                    }
                    @if (role() === 'EMPLOYEE' && c.active) {
                      @if (!c.costEur) {
                        <button type="button" class="btn btn--small" (click)="enrol(c)">{{ 'catalogue.enrol' | transloco }}<span class="visually-hidden"> {{ c.title }}</span></button>
                      }
                      <button type="button" class="btn btn--small" (click)="openRequest(c)">{{ 'catalogue.request' | transloco }}<span class="visually-hidden"> {{ c.title }}</span></button>
                    }
                    @if (role() === 'MANAGER' && c.active) {
                      <button type="button" class="btn btn--small" (click)="openRecommend(c)">{{ 'catalogue.recommend' | transloco }}<span class="visually-hidden"> {{ c.title }}</span></button>
                    }
                    @if (role() === 'TRAINING') {
                      <button type="button" class="btn btn--small" (click)="openEdit(c)">{{ 'common.edit' | transloco }}<span class="visually-hidden"> {{ c.title }}</span></button>
                      @if (c.active) {
                        <button type="button" class="btn btn--small btn--danger" (click)="openDeactivate(c)">{{ 'catalogue.deactivate' | transloco }}<span class="visually-hidden"> {{ c.title }}</span></button>
                      } @else {
                        <button type="button" class="btn btn--small" (click)="activate(c)">{{ 'catalogue.activate' | transloco }}<span class="visually-hidden"> {{ c.title }}</span></button>
                      }
                    }
                  </td>
                </tr>
              } @empty {
                <tr><td colspan="6" class="empty">{{ 'common.noResults' | transloco }}</td></tr>
              }
            </tbody>
          </table>
        </div>
        <div class="pager">
          <span>{{ 'common.range' | transloco: { from: d.total ? d.page * d.size + 1 : 0, to: d.page * d.size + d.items.length, total: d.total } }}</span>
          <button type="button" class="btn btn--small" [disabled]="d.page === 0" (click)="go(-1)">{{ 'common.previous' | transloco }}</button>
          <button type="button" class="btn btn--small" [disabled]="(d.page + 1) * d.size >= d.total" (click)="go(1)">{{ 'common.next' | transloco }}</button>
        </div>
      </section>
    } @else {
      <div class="skeleton" aria-busy="true"></div>
    }

    <dialog class="dialog" #dialog aria-labelledby="dlg-title" (close)="mode.set(null)">
      @switch (mode()) {
        @case ('deactivate') {
          <h2 id="dlg-title">{{ 'catalogue.deactivateTitle' | transloco: { title: selected()?.title } }}</h2>
          <p>{{ 'catalogue.deactivateConsequence' | transloco: { count: selected()?.openMandatoryObligations } }}</p>
          <div class="row row--end">
            <button type="button" class="btn" autofocus (click)="close()">{{ 'common.cancel' | transloco }}</button>
            <button type="button" class="btn btn--danger" (click)="deactivate()">{{ 'catalogue.deactivate' | transloco }}</button>
          </div>
        }
        @case ('request') {
          <h2 id="dlg-title">{{ 'catalogue.requestTitle' | transloco: { title: selected()?.title } }}</h2>
          <form class="form" [formGroup]="requestForm" (ngSubmit)="submitRequest()" novalidate>
            <div class="field">
              <label for="r-cost">{{ 'requests.cost' | transloco }} (EUR)</label>
              <input id="r-cost" class="input" type="number" min="0" step="0.01" formControlName="costEur" />
            </div>
            <div class="field">
              <label for="r-just">{{ 'requests.justification' | transloco }}</label>
              <textarea id="r-just" class="textarea" formControlName="justification" maxlength="2000"
                        [attr.aria-invalid]="requestForm.controls.justification.invalid && requestForm.controls.justification.touched"></textarea>
              @if (requestForm.controls.justification.invalid && requestForm.controls.justification.touched) {
                <span class="error">⚠ {{ 'validation.required' | transloco }}</span>
              }
            </div>
            <p class="muted small">{{ 'requests.sequenceNote' | transloco }}</p>
            <div class="row row--end">
              <button type="button" class="btn" (click)="close()">{{ 'common.cancel' | transloco }}</button>
              <button type="submit" class="btn btn--primary">{{ 'requests.submit' | transloco }}</button>
            </div>
          </form>
        }
        @case ('recommend') {
          <h2 id="dlg-title">{{ 'catalogue.recommendTitle' | transloco: { title: selected()?.title } }}</h2>
          <fieldset class="people">
            <legend>{{ 'assignments.selectPeople' | transloco }}</legend>
            @for (m of team(); track m.id) {
              <label class="field--inline"><input type="checkbox" class="checkbox" [checked]="picked().has(m.id)" (change)="toggle(m.id)" /> {{ m.name }}</label>
            }
          </fieldset>
          <div class="row row--end">
            <button type="button" class="btn" (click)="close()">{{ 'common.cancel' | transloco }}</button>
            <button type="button" class="btn btn--primary" [disabled]="picked().size === 0" (click)="recommend()">{{ 'catalogue.recommend' | transloco }}</button>
          </div>
        }
        @case (null) {}
        @default {
          <h2 id="dlg-title">{{ (mode() === 'create' ? 'catalogue.create' : 'catalogue.editTitle') | transloco }}</h2>
          <form class="form" [formGroup]="courseForm" (ngSubmit)="saveCourse()" novalidate>
            @for (f of courseFields; track f.name) {
              <div class="field">
                <label [for]="'cf-' + f.name">{{ f.label | transloco }}@if (f.required) { <span aria-hidden="true"> *</span> }</label>
                @if (f.name === 'description') {
                  <textarea [id]="'cf-' + f.name" class="textarea" [formControlName]="f.name"></textarea>
                } @else {
                  <input [id]="'cf-' + f.name" class="input" [type]="f.type" [formControlName]="f.name"
                         [attr.aria-invalid]="courseForm.get(f.name)?.invalid && courseForm.get(f.name)?.touched" />
                }
                @if (courseForm.get(f.name)?.invalid && courseForm.get(f.name)?.touched) {
                  <span class="error">⚠ {{ 'validation.invalidField' | transloco }}</span>
                }
              </div>
            }
            <p class="muted small">{{ 'catalogue.activeRule' | transloco }}</p>
            <div class="row row--end">
              <button type="button" class="btn" (click)="close()">{{ 'common.cancel' | transloco }}</button>
              <button type="submit" class="btn btn--primary">{{ 'common.save' | transloco }}</button>
            </div>
          </form>
        }
      }
    </dialog>
  `,
  styles: `
    .filters.card { padding: var(--space-4); margin-bottom: var(--space-6); }
    .actions { display: flex; flex-wrap: wrap; gap: var(--space-1); justify-content: flex-end; }
    .people { max-height: 300px; overflow: auto; border: 1px solid var(--color-border-subtle); border-radius: var(--radius-md); margin: 0 0 var(--space-4); display: grid; gap: var(--space-1); }
  `,
})
export class Catalogue implements OnInit {
  private readonly api = inject(ApiService);
  private readonly auth = inject(AuthService);
  private readonly toasts = inject(ToastService);
  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  protected readonly role = this.auth.role;
  protected readonly data = signal<Page<Course> | null>(null);
  protected readonly loading = signal(false);
  protected readonly categories = signal<string[]>([]);
  protected readonly providers = signal<string[]>([]);
  protected readonly q = signal('');
  protected readonly category = signal('');
  protected readonly provider = signal('');
  protected readonly free = signal('');
  protected readonly active = signal('');
  protected readonly page = signal(0);
  protected readonly mode = signal<DialogMode | null>(null);
  protected readonly selected = signal<Course | null>(null);
  protected readonly team = signal<PersonRow[]>([]);
  protected readonly picked = signal(new Set<number>());

  protected readonly courseFields = [
    { name: 'title', label: 'catalogue.course', type: 'text', required: true },
    { name: 'description', label: 'catalogue.description', type: 'text', required: false },
    { name: 'category', label: 'catalogue.category', type: 'text', required: false },
    { name: 'durationHours', label: 'catalogue.duration', type: 'number', required: false },
    { name: 'costEur', label: 'catalogue.costEur', type: 'number', required: true },
    { name: 'provider', label: 'catalogue.provider', type: 'text', required: true },
    { name: 'externalUrl', label: 'catalogue.url', type: 'url', required: true },
  ] as const;

  protected readonly courseForm = new FormGroup({
    title: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(300)] }),
    description: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(4000)] }),
    category: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(100)] }),
    durationHours: new FormControl<number | null>(null, { validators: [Validators.min(0)] }),
    costEur: new FormControl<number | null>(0, { validators: [Validators.required, Validators.min(0)] }),
    provider: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(100)] }),
    externalUrl: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.pattern(/^https?:\/\/\S+$/)] }),
  });

  protected readonly requestForm = new FormGroup({
    costEur: new FormControl<number | null>(0, { validators: [Validators.required, Validators.min(0)] }),
    justification: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(2000)] }),
  });

  async ngOnInit(): Promise<void> {
    void this.load();
    try {
      const f = await this.api.get<{ categories: string[]; providers: string[] }>('/courses/facets');
      this.categories.set(f.categories);
      this.providers.set(f.providers);
    } catch {
      // Filters stay empty; search still works.
    }
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    try {
      this.data.set(await this.api.get<Page<Course>>('/courses', {
        q: this.q(), category: this.category(), provider: this.provider(), free: this.free(), active: this.active(), page: this.page(), size: 20,
      }));
    } catch (e) {
      this.toasts.error(e);
    } finally {
      this.loading.set(false);
    }
  }

  protected go(delta: number): void {
    this.page.update((p) => Math.max(0, p + delta));
    void this.load();
  }

  protected async enrol(c: Course): Promise<void> {
    try {
      await this.api.post('/enrolments', { courseId: c.courseId });
      this.toasts.success('catalogue.enrolled', { title: c.title });
    } catch (e) {
      this.toasts.error(e);
    }
  }

  protected openRequest(c: Course): void {
    this.selected.set(c);
    this.requestForm.reset({ costEur: c.costEur ?? 0, justification: '' });
    this.open('request');
  }

  protected async submitRequest(): Promise<void> {
    this.requestForm.markAllAsTouched();
    const c = this.selected();
    if (this.requestForm.invalid || !c) {
      return;
    }
    try {
      await this.api.post('/requests', { courseId: c.courseId, costEur: this.requestForm.value.costEur, durationHours: c.durationHours, justification: this.requestForm.value.justification });
      this.toasts.success('requests.submitted');
      this.close();
    } catch (e) {
      this.toasts.error(e);
    }
  }

  protected async openRecommend(c: Course): Promise<void> {
    this.selected.set(c);
    this.picked.set(new Set());
    if (this.team().length === 0) {
      try {
        this.team.set((await this.api.get<TeamView>('/team')).members);
      } catch (e) {
        this.toasts.error(e);
        return;
      }
    }
    this.open('recommend');
  }

  protected toggle(id: number): void {
    const next = new Set(this.picked());
    if (next.has(id)) {
      next.delete(id);
    } else {
      next.add(id);
    }
    this.picked.set(next);
  }

  protected async recommend(): Promise<void> {
    try {
      const res = await this.api.post<{ created: number }>('/assignments/recommendations', { courseId: this.selected()!.courseId, employeeIds: [...this.picked()] });
      this.toasts.success('catalogue.recommended', { count: res.created });
      this.close();
    } catch (e) {
      this.toasts.error(e);
    }
  }

  protected openCreate(): void {
    this.selected.set(null);
    this.courseForm.reset({ title: '', description: '', category: '', durationHours: null, costEur: 0, provider: '', externalUrl: '' });
    this.open('create');
  }

  protected openEdit(c: Course): void {
    this.selected.set(c);
    this.courseForm.reset({
      title: c.title, description: c.description ?? '', category: c.category ?? '', durationHours: c.durationHours,
      costEur: c.costEur, provider: c.provider, externalUrl: c.externalUrl ?? '',
    });
    this.open('edit');
  }

  protected async saveCourse(): Promise<void> {
    this.courseForm.markAllAsTouched();
    if (this.courseForm.invalid) {
      (document.querySelector('dialog [aria-invalid="true"]') as HTMLElement | null)?.focus();
      return;
    }
    const body = { ...this.courseForm.getRawValue() };
    try {
      const c = this.selected();
      if (c) {
        await this.api.put(`/courses/${c.courseId}`, { ...body, version: c.version });
      } else {
        await this.api.post('/courses', body);
      }
      this.toasts.success('common.saved');
      this.close();
      await this.load();
    } catch (e) {
      this.toasts.error(e);
    }
  }

  protected openDeactivate(c: Course): void {
    this.selected.set(c);
    this.open('deactivate');
  }

  protected async deactivate(): Promise<void> {
    try {
      await this.api.post(`/courses/${this.selected()!.courseId}/deactivate`);
      this.toasts.success('catalogue.deactivated');
      this.close();
      await this.load();
    } catch (e) {
      this.toasts.error(e);
    }
  }

  protected async activate(c: Course): Promise<void> {
    try {
      await this.api.post(`/courses/${c.courseId}/activate`);
      this.toasts.success('catalogue.activated');
      await this.load();
    } catch (e) {
      this.toasts.error(e);
    }
  }

  private open(mode: DialogMode): void {
    this.mode.set(mode);
    this.dialog().nativeElement.showModal();
  }

  protected close(): void {
    this.dialog().nativeElement.close();
  }
}
