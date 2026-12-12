import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { TrainingRequest } from '../../core/api/models';
import { RequestTable } from './request-table';

/** Employee requests (S-08): submitted from the catalogue or a paid certification. */
@Component({
  selector: 'klx-my-requests',
  imports: [TranslocoPipe, RouterLink, RequestTable],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'requests.mineTitle' | transloco }}</h1>
        <p>{{ 'requests.mineSubtitle' | transloco }}</p>
      </div>
      <a class="btn btn--primary" routerLink="/catalogue">{{ 'requests.new' | transloco }}</a>
    </div>
    <section class="card">
      @if (requests(); as r) {
        <klx-request-table [requests]="r" [showEmployee]="false" [caption]="'requests.mineTitle' | transloco" />
      } @else {
        <div class="skeleton" aria-busy="true"></div>
      }
    </section>
  `,
})
export class MyRequests implements OnInit {
  private readonly api = inject(ApiService);
  protected readonly requests = signal<TrainingRequest[] | null>(null);

  async ngOnInit(): Promise<void> {
    this.requests.set(await this.api.get<TrainingRequest[]>('/requests'));
  }
}
