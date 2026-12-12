import { Component, Pipe, PipeTransform, input, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { TrainingRequest } from '../../core/api/models';
import { LanguageService } from '../../core/i18n/language.service';
import { DayPipe, EurPipe } from '../../shared/format/format.pipes';
import { RequestTable } from './request-table';

@Pipe({ name: 'transloco' })
class TestTranslocoPipe implements PipeTransform {
  transform(key: string, params?: Record<string, unknown>): string {
    return key + (params ? JSON.stringify(params) : '');
  }
}

@Component({ selector: 'klx-status', template: '' })
class TestStatusBadge {
  readonly value = input.required<string>();
}

describe('RequestTable learning suggestions', () => {
  it('shows progress and retains the manual approval action', async () => {
    await TestBed.configureTestingModule({
      imports: [RequestTable],
      providers: [{ provide: LanguageService, useValue: { language: signal('en') } }],
    }).overrideComponent(RequestTable, {
      set: { imports: [TestTranslocoPipe, DayPipe, EurPipe, TestStatusBadge] },
    }).compileComponents();
    const request: TrainingRequest = {
      id: 'R1', employeeId: 11, employeeName: 'Alex', courseId: null, courseTitle: null,
      certificationId: 'C1', certificationName: 'Certification', requestDate: '2026-03-05', costEur: 0,
      durationHours: null, justification: null, costCentre: null, state: 'PENDING', nextRole: 'MANAGER',
      stages: ['MANAGER', 'TRAINING'], decisions: [], paid: false, implemented: false, seededState: null,
      learningEvidence: null, learningRecommendation: {
        suggestion: 'APPROVE', progressPercent: 80, courses: 2, completedCourses: 1, incompleteRecords: 1,
        missingDateRecords: 1, missingIdentityRecords: 0, missingProgressRecords: 0,
        periodStart: '2025-03-06', periodEnd: '2026-03-05',
      },
    };
    const fixture = TestBed.createComponent(RequestTable);
    fixture.componentRef.setInput('requests', [request]);
    fixture.componentRef.setInput('actionable', true);
    const decisions: boolean[] = [];
    fixture.componentInstance.decide.subscribe(value => decisions.push(value.approve));
    await fixture.whenStable();
    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('requests.recommendationAPPROVE');
    expect(root.textContent).toContain('"progress":80');
    expect(root.textContent).toContain('requests.recommendationNotice');
    root.querySelector<HTMLButtonElement>('.actions button')?.click();
    expect(decisions).toEqual([true]);

    fixture.componentRef.setInput('requests', [{
      ...request, learningRecommendation: {
        suggestion: 'REVIEW', progressPercent: null, courses: 0, completedCourses: 0, incompleteRecords: 1,
        missingDateRecords: 1, missingIdentityRecords: 0, missingProgressRecords: 0,
        periodStart: '2025-03-06', periodEnd: '2026-03-05',
      },
    }]);
    await fixture.whenStable();
    expect(root.textContent).toContain('requests.recommendationREVIEW');
    expect(root.textContent).toContain('requests.recommendationProgressUnavailable');
    fixture.destroy();
  });
});
