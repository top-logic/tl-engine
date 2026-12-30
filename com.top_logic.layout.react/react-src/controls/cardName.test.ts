import { afterEach, describe, expect, it } from 'vitest';
import { inputCardName } from './cardName';

const ROW = 'Flow temperature';

function nameOf(content: string, row: string | null = ROW): string | null {
  document.body.innerHTML = `<div role="option">${content}</div>`;
  return inputCardName(document.body.firstElementChild!, row);
}

describe('the name of a card consisting of inputs', () => {
  afterEach(() => {
    document.body.innerHTML = '';
  });

  const field = (label: string, input: string, id = 'l') =>
    `<div class="tl-form-field"><label id="${id}">${label}<span aria-hidden="true"> *</span></label>${input}</div>`;

  it('is the label and the value of the input and the row', () => {
    expect(nameOf(field('Unit', '<input aria-labelledby="l" value="22">'))).toBe('Unit 22, Flow temperature');
    expect(nameOf(field('Unit', '<input aria-labelledby="l" value="22">'), null)).toBe('Unit 22');
    expect(nameOf(field('Unit', '<input aria-labelledby="l">'))).toBe('Unit, Flow temperature');
    expect(nameOf('<input>', null)).toBeNull();
  });

  it('joins several inputs', () => {
    expect(nameOf(field('From', '<input aria-labelledby="a" value="1">', 'a')
      + field('To', '<textarea aria-labelledby="b">2</textarea>', 'b'))).toBe('From 1, To 2, Flow temperature');
  });

  it('takes the shown value of a dropdown, not its placeholder, and a dropdown as one input', () => {
    const dropdown = (value: string) =>
      field('Unit', `<div role="combobox" aria-labelledby="l">${value}<input value="x"></div>`);
    expect(nameOf(dropdown('<span>Celsius</span>'))).toBe('Unit Celsius, Flow temperature');
    expect(nameOf(dropdown('<span class="tl-select__placeholder">None</span>'))).toBe('Unit, Flow temperature');
  });

  it('never holds a password', () => {
    expect(nameOf(field('Key', '<input type="password" aria-labelledby="l" value="secret">'))).toBe('Key, Flow temperature');
  });

  it('counts the messages of a form field to its input', () => {
    expect(nameOf(field('Unit', '<input aria-labelledby="l" value="22"><p>Too high</p>'))).toBe('Unit 22, Flow temperature');
  });

  it('is left to the content where that has a text or a named element, or no input', () => {
    expect(nameOf('<span>Pump</span>' + field('Unit', '<input aria-labelledby="l">'))).toBeNull();
    expect(nameOf('<button aria-label="Open"></button>' + field('Unit', '<input aria-labelledby="l">'))).toBeNull();
    expect(nameOf('<span>Pump</span>')).toBeNull();
  });
});
