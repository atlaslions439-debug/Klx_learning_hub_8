import { assistantAnswerSegments } from './assistant-panel';

describe('assistantAnswerSegments', () => {
  it('links only HTTPS URLs on supported learning-provider domains', () => {
    expect(assistantAnswerSegments('Course: https://www.linkedin.com/learning/example.')).toEqual([
      { text: 'Course: ' },
      { text: 'https://www.linkedin.com/learning/example', url: 'https://www.linkedin.com/learning/example' },
      { text: '.' },
    ]);
  });

  it('leaves untrusted or non-HTTPS URLs as plain text', () => {
    expect(assistantAnswerSegments('https://linkedin.com.attacker.test/course and http://pluralsight.com/course'))
      .toEqual([{ text: 'https://linkedin.com.attacker.test/course and http://pluralsight.com/course' }]);
  });
});
