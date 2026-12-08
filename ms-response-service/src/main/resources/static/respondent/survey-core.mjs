// Pure form logic; no token persistence, logging, or browser dependencies.
export class AnswerError extends Error {
  constructor(message, index) { super(message); this.index = index; }
}
export function fieldName(index) { return `answer-${index}`; }
export function prepareQuestions(questions) {
  const types = new Set(['TEXT','TEXTAREA','SINGLE_CHOICE','MULTIPLE_CHOICE','RATING','YES_NO']);
  const ids = new Set();
  if (!Array.isArray(questions) || !questions.length) throw new Error('Invalid survey definition');
  for (const q of questions) {
    if (!q || typeof q.id !== 'string' || !q.id || ids.has(q.id) || typeof q.text !== 'string' || !types.has(q.type)) throw new Error('Invalid question definition');
    ids.add(q.id);
    if (q.type.includes('CHOICE') && (!Array.isArray(q.options) || !q.options.length || q.options.some(x => typeof x !== 'string'))) throw new Error('Invalid choices');
    if (q.type === 'RATING' && (!Number.isFinite(q.minRating) || !Number.isFinite(q.maxRating) || q.minRating >= q.maxRating)) throw new Error('Invalid rating bounds');
  }
  return [...questions].sort((a,b) => (a.order ?? 0) - (b.order ?? 0));
}
export function buildSubmission(questions, data) {
  const answers = [];
  questions.forEach((q, index) => {
    const values = data.getAll(fieldName(index));
    const raw = values[0];
    const empty = q.type === 'MULTIPLE_CHOICE' ? values.length === 0 : raw == null || String(raw).trim() === '';
    if (empty) {
      if (q.required) throw new AnswerError('Please answer this required question.', index);
      return;
    }
    let value;
    switch (q.type) {
      case 'TEXT': case 'TEXTAREA': value = String(raw); break;
      case 'SINGLE_CHOICE':
        if (!q.options.includes(raw)) throw new AnswerError('Please choose one of the listed options.', index);
        value = raw; break;
      case 'MULTIPLE_CHOICE':
        if (values.some(x => !q.options.includes(x)) || new Set(values).size !== values.length) throw new AnswerError('Please choose from the listed options.', index);
        value = values; break;
      case 'RATING':
        value = Number(raw);
        if (!Number.isFinite(value) || value < q.minRating || value > q.maxRating) throw new AnswerError(`Enter a number between ${q.minRating} and ${q.maxRating}.`, index);
        break;
      case 'YES_NO':
        if (raw !== 'true' && raw !== 'false') throw new AnswerError('Please select Yes or No.', index);
        value = raw === 'true'; break;
      default: throw new AnswerError('This question type is not supported.', index);
    }
    answers.push({ questionId:q.id, value });
  });
  return { answers };
}
