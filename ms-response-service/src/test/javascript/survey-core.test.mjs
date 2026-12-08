import test from 'node:test';
import assert from 'node:assert/strict';
import { prepareQuestions, buildSubmission, AnswerError } from '../../main/resources/static/respondent/survey-core.mjs';
const q = (type, extra = {}) => ({id:type, text:'Question', type, required:true, order:1, options:['A','B'], minRating:0, maxRating:5, ...extra});
const data = (...values) => { const result = new FormData(); values.forEach((value,index) => { if (Array.isArray(value)) value.forEach(x => result.append(`answer-${index}`,x)); else if (value != null) result.append(`answer-${index}`,value); }); return result; };

test('all six types preserve backend IDs and JSON value types', () => {
  const questions = ['TEXT','TEXTAREA','SINGLE_CHOICE','MULTIPLE_CHOICE','RATING','YES_NO'].map(type => q(type));
  assert.deepEqual(buildSubmission(questions,data('hello','a comment','A',['A','B'],'0','false')).answers,
    [{questionId:'TEXT',value:'hello'},{questionId:'TEXTAREA',value:'a comment'},{questionId:'SINGLE_CHOICE',value:'A'},
      {questionId:'MULTIPLE_CHOICE',value:['A','B']},{questionId:'RATING',value:0},{questionId:'YES_NO',value:false}]);
});
test('required missing, whitespace-only text and unselected checkbox groups are rejected', () => {
  for (const type of ['TEXT','TEXTAREA','SINGLE_CHOICE','MULTIPLE_CHOICE','RATING','YES_NO']) {
    assert.throws(() => buildSubmission([q(type)],data()), AnswerError);
  }
  assert.throws(() => buildSubmission([q('TEXT')],data('  ')), AnswerError);
});
test('optional unanswered questions are omitted rather than sent as null', () => {
  assert.deepEqual(buildSubmission([q('TEXT',{required:false}),q('MULTIPLE_CHOICE',{required:false})],data(' ',[])),{answers:[]});
});
test('rating bounds are inclusive and decimals are valid', () => {
  for (const value of ['0','5','2.5']) assert.equal(buildSubmission([q('RATING')],data(value)).answers[0].value,Number(value));
  for (const value of ['-1','6','NaN','Infinity','abc']) assert.throws(() => buildSubmission([q('RATING')],data(value)),AnswerError);
});
test('choices must match configured options and duplicates are rejected', () => {
  assert.throws(() => buildSubmission([q('SINGLE_CHOICE')],data('C')),AnswerError);
  assert.throws(() => buildSubmission([q('MULTIPLE_CHOICE')],data(['A','C'])),AnswerError);
  assert.throws(() => buildSubmission([q('MULTIPLE_CHOICE')],data(['A','A'])),AnswerError);
  assert.throws(() => buildSubmission([q('YES_NO')],data('yes')),AnswerError);
});
test('display ordering does not mutate definitions or regenerate question IDs', () => {
  const original=[q('TEXT',{order:2}),q('YES_NO',{order:1})];
  assert.deepEqual(prepareQuestions(original).map(x=>x.id),['YES_NO','TEXT']);
  assert.deepEqual(original.map(x=>x.id),['TEXT','YES_NO']);
});
test('malformed or unsupported definitions fail before rendering', () => {
  for (const questions of [[],[q('UNKNOWN')],[q('TEXT'),q('TEXT')],[q('RATING',{minRating:5,maxRating:1})],[q('SINGLE_CHOICE',{options:[]})]]) {
    assert.throws(()=>prepareQuestions(questions));
  }
});
