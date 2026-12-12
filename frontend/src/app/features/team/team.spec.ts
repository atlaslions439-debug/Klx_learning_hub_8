import { Component, Pipe, PipeTransform, input, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { RouterLink, provideRouter } from '@angular/router';
import { TranslocoService } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { TeamView } from '../../core/api/models';
import { LanguageService } from '../../core/i18n/language.service';
import { ToastService } from '../../core/notify/toast.service';
import { DayPipe, RatePipe } from '../../shared/format/format.pipes';
import { KpiTile } from '../../shared/ui/kpi-tile';
import { Team } from './team';

@Pipe({ name: 'transloco', standalone: true })
class TestTranslocoPipe implements PipeTransform {
  transform(key: string): string { return key; }
}

@Component({ selector: 'klx-status', template: '' })
class TestStatusBadge {
  readonly value = input.required<string>();
}

@Component({ selector: 'klx-status-bar', template: '' })
class TestStatusBar {
  readonly counts = input.required<Record<string, number>>();
  readonly caption = input.required<string>();
}

const view: TeamView = {
  referenceDate: '2026-01-01',
  summary: {
    activeHeadcount: 2, employeeStatus: { AT_RISK: 1, NON_COMPLIANT: 1 }, obligationState: {},
    employeeRate: { numerator: 1, denominator: 2 }, obligationRate: { numerator: 1, denominator: 2 },
  },
  members: [
    { id: 1, name: 'Alex', primaryBu: null, buBucket: '', category: '', team: null, status: 'AT_RISK',
      obligations: 1, atRisk: 1, overdue: 0, nextDeadline: null, nextDeadlineTitle: null },
    { id: 2, name: 'Sam', primaryBu: null, buBucket: '', category: '', team: null, status: 'NON_COMPLIANT',
      obligations: 1, atRisk: 0, overdue: 1, nextDeadline: null, nextDeadlineTitle: null },
  ],
};

describe('Team quick filters', () => {
  it('filters members and stays in sync with the status selector', async () => {
    await TestBed.configureTestingModule({
      imports: [Team],
      providers: [
        provideRouter([]),
        { provide: ApiService, useValue: { get: vi.fn().mockResolvedValue(view) } },
        { provide: LanguageService, useValue: { language: signal('en') } },
        { provide: ToastService, useValue: {} },
        { provide: TranslocoService, useValue: {} },
      ],
    }).overrideComponent(Team, {
      set: { imports: [TestTranslocoPipe, RouterLink, DayPipe, RatePipe, KpiTile, TestStatusBadge, TestStatusBar] },
    }).compileComponents();
    const fixture = TestBed.createComponent(Team);
    await fixture.whenStable();
    const root: HTMLElement = fixture.nativeElement;
    const buttons = root.querySelectorAll<HTMLButtonElement>('.quick-filters button');
    buttons[1].click();
    await fixture.whenStable();
    expect(root.querySelector('#team-members-table tbody')?.textContent).toContain('Alex');
    expect(root.querySelector('#team-members-table tbody')?.textContent).not.toContain('Sam');
    expect(root.querySelector<HTMLSelectElement>('#team-status')?.value).toBe('AT_RISK');
    expect(buttons[1].getAttribute('aria-pressed')).toBe('true');

    const select = root.querySelector<HTMLSelectElement>('#team-status');
    if (!select) throw new Error('Status selector not found');
    select.value = 'NON_COMPLIANT';
    select.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    expect(root.querySelector('#team-members-table tbody')?.textContent).toContain('Sam');
    expect(root.querySelector('#team-members-table tbody')?.textContent).not.toContain('Alex');
    expect(buttons[2].getAttribute('aria-pressed')).toBe('true');
    fixture.destroy();
  });
});
