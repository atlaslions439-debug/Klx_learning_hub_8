import { Component, ElementRef, OnInit, inject, signal, viewChild } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { TranslocoPipe } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { TrainingRequest } from '../../core/api/models';
import { AuthService } from '../../core/auth/auth.service';
import { ToastService } from '../../core/notify/toast.service';
import { RequestTable } from './request-table';

/**
 * Approval queue (S-09): each role sees only the requests waiting at its own stage of the fixed
 * Manager → Training → Finance sequence (FD §2.9, AT09). Finance sees paid requests only.
 */
@Component({
  selector: 'klx-approvals',
  imports: [ReactiveFormsModule, TranslocoPipe, RequestTable],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'approvals.title' | transloco }}</h1>
        <p>{{ 'approvals.subtitle.' + auth.role() | transloco }}</p>
      </div>
    </div>
    <div class="stack">
      <section class="card" aria-labelledby="pending-title">
        <h2 id="pending-title">{{ 'approvals.pending' | transloco }} ({{ pending()?.length ?? 0 }})</h2>
        @if (pending(); as p) {
          <klx-request-table [requests]="p" [actionable]="true" [caption]="'approvals.pending' | transloco" (decide)="openDecision($event.request, $event.approve)" />
        } @else { <div class="skeleton" aria-busy="true"></div> }
      </section>
      <section class="card" aria-labelledby="all-title">
        <div class="card__header">
          <h2 id="all-title">{{ 'approvals.visible' | transloco }}</h2>
          <div class="field field--inline">
            <label for="a-state">{{ 'requests.state' | transloco }}</label>
            <select id="a-state" class="select" (change)="state.set($any($event.target).value); loadAll()">
              <option value="">{{ 'common.all' | transloco }}</option>
              <option value="PENDING">{{ 'status.PENDING' | transloco }}</option>
              <option value="APPROVED">{{ 'status.APPROVED' | transloco }}</option>
              <option value="REJECTED">{{ 'status.REJECTED' | transloco }}</option>
            </select>
          </div>
        </div>
        @if (all(); as a) {
          <klx-request-table [requests]="a" [caption]="'approvals.visible' | transloco" />
        }
      </section>
    </div>

    <dialog class="dialog" #dialog aria-labelledby="dec-title">
      <h2 id="dec-title">{{ (approve() ? 'approvals.confirmApprove' : 'approvals.confirmReject') | transloco: { id: current()?.id } }}</h2>
      <form class="form" (submit)="$event.preventDefault(); decide()">
        <div class="field">
          <label for="dec-comment">{{ 'approvals.comment' | transloco }}</label>
          <textarea id="dec-comment" class="textarea" [formControl]="comment" maxlength="1000"></textarea>
        </div>
        @if (!approve()) { <p class="muted small">{{ 'approvals.rejectNote' | transloco }}</p> }
        <div class="row row--end">
          <button type="button" class="btn" autofocus (click)="dialog.close()">{{ 'common.cancel' | transloco }}</button>
          <button type="submit" class="btn" [class.btn--primary]="approve()" [class.btn--danger]="!approve()">
            {{ (approve() ? 'requests.approve' : 'requests.reject') | transloco }}</button>
        </div>
      </form>
    </dialog>
  `,
})
export class Approvals implements OnInit {
  private readonly api = inject(ApiService);
  private readonly toasts = inject(ToastService);
  protected readonly auth = inject(AuthService);
  private readonly dialogRef = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  protected readonly pending = signal<TrainingRequest[] | null>(null);
  protected readonly all = signal<TrainingRequest[] | null>(null);
  protected readonly state = signal('');
  protected readonly current = signal<TrainingRequest | null>(null);
  protected readonly approve = signal(true);
  protected readonly comment = new FormControl('', { nonNullable: true, validators: [Validators.maxLength(1000)] });

  ngOnInit(): void {
    void this.loadPending();
    void this.loadAll();
  }

  private async loadPending(): Promise<void> {
    try {
      this.pending.set(await this.api.get<TrainingRequest[]>('/approvals/pending'));
    } catch (e) {
      this.toasts.error(e);
    }
  }

  protected async loadAll(): Promise<void> {
    try {
      this.all.set(await this.api.get<TrainingRequest[]>('/requests', { state: this.state() }));
    } catch (e) {
      this.toasts.error(e);
    }
  }

  protected openDecision(r: TrainingRequest, approve: boolean): void {
    this.current.set(r);
    this.approve.set(approve);
    this.comment.setValue('');
    this.dialogRef().nativeElement.showModal();
  }

  protected async decide(): Promise<void> {
    const r = this.current();
    if (!r) {
      return;
    }
    try {
      const updated = await this.api.post<TrainingRequest>(`/requests/${r.id}/decision`, { approve: this.approve(), comment: this.comment.value });
      this.toasts.success('approvals.decided', { id: r.id, state: updated.state });
      this.dialogRef().nativeElement.close();
      await Promise.all([this.loadPending(), this.loadAll()]);
    } catch (e) {
      this.toasts.error(e);
    }
  }
}
