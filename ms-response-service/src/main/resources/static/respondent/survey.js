import { AnswerError, fieldName, prepareQuestions, buildSubmission } from './survey-core.mjs';

const app = document.getElementById('app');
let token;
let survey;
let questions;
let submitting = false;
function element(tag, className, text) {
  const el = document.createElement(tag);
  if (className) el.className = className;
  if (text !== undefined) el.textContent = text;
  return el;
}
function state(title, message, { retry = false, success = false } = {}) {
  app.replaceChildren(); app.setAttribute('aria-busy', 'false');
  app.append(element('div', 'eyebrow', 'USIU-Africa · University feedback'));
  const panel = element('section', 'panel state-panel');
  panel.append(element('span', `state-icon${success ? ' success' : ''}`, success ? '✓' : 'i'));
  panel.append(element('h1', '', title));
  const paragraph = element('p', '', message); paragraph.setAttribute('role', 'status'); panel.append(paragraph);
  if (retry) { const button = element('button', '', 'Try again'); button.type = 'button'; button.addEventListener('click', load); panel.append(button); }
  app.append(panel); app.focus();
}
function accessError(status) {
  if (status === 404) { state('Invitation not found', 'This invitation link is invalid or is no longer available. Please contact the person who invited you.'); return true; }
  if (status === 410) { state('This survey is unavailable', 'The survey is closed or is outside its response period. Please contact the survey organizer if you need help.'); return true; }
  if (status === 409) { state('You have already responded', 'A response has already been recorded for this invitation. Thank you for sharing your feedback.', {success:true}); return true; }
  return false;
}
async function readJson(response) { try { return await response.json(); } catch { return null; } }
async function load() {
  if (!token) { state('Your invitation link is incomplete', 'Open the Complete Survey link from your invitation email.'); return; }
  app.setAttribute('aria-busy', 'true');
  try {
    const response = await fetch(`/api/v1/public/surveys/${encodeURIComponent(token)}`, {cache:'no-store',referrerPolicy:'no-referrer',headers:{Accept:'application/json'}});
    if (accessError(response.status)) return;
    if (!response.ok) throw new Error('Unavailable');
    survey = await readJson(response);
    if (!survey || typeof survey.title !== 'string' || !survey.settings) throw new Error('Invalid definition');
    questions = prepareQuestions(survey.questions);
    render();
  } catch { state('We couldn’t open your survey', 'The service may be temporarily unavailable. Your invitation has not been submitted. Please try again shortly.', {retry:true}); }
}
function render() {
  app.replaceChildren(); app.setAttribute('aria-busy', 'false'); document.title = `${survey.title} · USIU-Africa`;
  app.append(element('div', 'eyebrow', 'A better university, together'));
  const intro = element('section', 'panel intro');
  intro.append(element('span', 'badge', survey.settings.anonymous ? 'ANONYMOUS SURVEY' : 'INVITATION-ONLY SURVEY'));
  intro.append(element('h1', '', survey.title));
  if (survey.description) intro.append(element('p', 'description', survey.description));
  intro.append(element('p', 'privacy-note', survey.settings.anonymous ? 'This survey is marked anonymous. Avoid sharing your name, email, or identifying details in your answers.' : 'This survey is linked to your invitation.'));
  const progressRow = element('div', 'progress-row');
  const count = element('span', '', `0 of ${questions.length} answered`);
  progressRow.append(count, element('span', '', 'Required questions are marked'));
  const track = element('div', 'progress-track'); track.setAttribute('aria-hidden', 'true');
  const fill = element('span', 'progress-fill'); track.append(fill); intro.append(progressRow, track); app.append(intro);
  const form = element('form'); form.noValidate = true;
  const fieldsets = [];
  questions.forEach((q, index) => {
    const fieldset = element('fieldset', 'panel question');
    const legend = element('legend'); legend.id = `label-${index}`;
    legend.append(element('span', 'question-number', String(index + 1).padStart(2, '0')), document.createTextNode(q.text));
    if (q.required) legend.append(element('span', 'required-label', 'Required'));
    const body = element('div', 'question-body'); const name = fieldName(index);
    const hintId = `hint-${index}`; const errorId = `error-${index}`;
    const configure = input => { input.name = name; input.setAttribute('aria-labelledby', legend.id); input.setAttribute('aria-describedby', `${hintId} ${errorId}`); return input; };
    const hint = element('p', 'help'); hint.id = hintId;
    if (q.type === 'TEXT' || q.type === 'TEXTAREA' || q.type === 'RATING') {
      const input = configure(element(q.type === 'TEXTAREA' ? 'textarea' : 'input'));
      input.id = `input-${index}`;
      if (q.type !== 'TEXTAREA') input.type = q.type === 'RATING' ? 'number' : 'text';
      if (q.type === 'RATING') { input.min = q.minRating; input.max = q.maxRating; input.step = 'any'; input.inputMode = 'decimal'; hint.textContent = `Enter a number from ${q.minRating} to ${q.maxRating}.`; }
      if (q.required) input.required = true;
      body.append(hint, input);
    } else {
      const multiple = q.type === 'MULTIPLE_CHOICE';
      hint.textContent = multiple ? 'Select all that apply.' : 'Select one option.'; body.append(hint);
      const options = q.type === 'YES_NO' ? [{label:'Yes',value:'true'}, {label:'No',value:'false'}] : q.options.map(option => ({label:option,value:option}));
      options.forEach((option, optionIndex) => {
        const label = element('label', 'choice'); const input = element('input');
        input.type = multiple ? 'checkbox' : 'radio'; input.name = name; input.value = option.value; input.id = `input-${index}-${optionIndex}`;
        input.setAttribute('aria-describedby', `${hintId} ${errorId}`);
        if (!multiple && q.required) input.required = true;
        label.append(input, element('span', '', option.label)); body.append(label);
      });
    }
    const error = element('p', 'answer-error'); error.id = errorId; error.hidden = true;
    body.append(error); fieldset.append(legend, body); fieldsets.push(fieldset); form.append(fieldset);
  });
  const notice = element('div', 'notice'); notice.hidden = true; notice.setAttribute('role', 'alert');
  const actions = element('div', 'actions');
  actions.append(element('p', '', 'Take a moment to review your answers before submitting.'));
  const submit = element('button', '', 'Submit feedback'); submit.type = 'submit'; actions.append(submit);
  form.append(notice, actions); app.append(form);
  const clearErrors = () => { notice.hidden = true; fieldsets.forEach(fieldset => {
    fieldset.classList.remove('has-error'); const error = fieldset.querySelector('.answer-error'); error.hidden = true;
    fieldset.querySelectorAll('input,textarea').forEach(input => input.removeAttribute('aria-invalid'));
  }); };
  form.addEventListener('input', () => {
    const data = new FormData(form);
    const answered = questions.filter((q,i) => data.getAll(fieldName(i)).some(value => String(value).trim() !== '')).length;
    count.textContent = `${answered} of ${questions.length} answered`; fill.style.width = `${answered / questions.length * 100}%`;
  });
  form.addEventListener('submit', async event => {
    event.preventDefault(); if (submitting) return; clearErrors();
    if (!form.reportValidity()) return;
    let body;
    try { body = buildSubmission(questions, new FormData(form)); }
    catch (error) {
      if (error instanceof AnswerError) {
        const fieldset = fieldsets[error.index]; fieldset.classList.add('has-error');
        const message = fieldset.querySelector('.answer-error'); message.textContent = error.message; message.hidden = false;
        const input = fieldset.querySelector('input,textarea'); input.setAttribute('aria-invalid','true'); input.focus();
      }
      return;
    }
    submitting = true; submit.disabled = true; submit.textContent = 'Submitting…';
    try {
      const response = await fetch(`/api/v1/public/surveys/${encodeURIComponent(token)}/responses`, {method:'POST',cache:'no-store',referrerPolicy:'no-referrer',headers:{'Content-Type':'application/json',Accept:'application/json'},body:JSON.stringify(body)});
      if (accessError(response.status)) return;
      const data = await readJson(response);
      if (response.ok && data?.success === true) { state('Thank you for your feedback', data.message || 'Your response has been recorded.', {success:true}); return; }
      notice.textContent = response.status === 400 ? (data?.detail || 'Please review your answers and try again.') : 'We couldn’t confirm whether your response was saved. Your answers remain on this page. Please check the service before submitting again.' + (survey.settings.allowMultipleResponses ? ' Submitting again may create another response.' : ' Duplicate submissions are prevented for this invitation.');
      notice.hidden = false; notice.tabIndex = -1; notice.focus();
    } catch {
      notice.textContent = 'We couldn’t confirm your submission. Your answers may have been saved. Keep this page open and check your connection before trying again.' + (survey.settings.allowMultipleResponses ? ' This survey allows multiple responses, so submitting again may create another response.' : ' Duplicate submissions are prevented for this invitation.');
      notice.hidden = false; notice.tabIndex = -1; notice.focus();
    } finally { submitting = false; submit.disabled = false; submit.textContent = 'Submit feedback'; }
  });
}
try { const match = location.pathname.match(/^\/survey\/([^/]+)\/?$/); token = match ? decodeURIComponent(match[1]) : null; }
catch { token = null; }
// Nothing is stored in local/session storage, cookies, logs, or third-party telemetry.
load();
