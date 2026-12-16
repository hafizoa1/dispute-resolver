import { describe, expect, it } from 'vitest';
import {
  canSave, discardChanges, editDraft, hasConflict, initialDraft, isDirty, keepMyText, markSaving, syncWithServer,
  takeNewerVersion,
} from './defenceDraft';

// Each case plays out two tabs on the same dispute: this editor is tab A, and the "server"
// text changes because tab B saved a new defence (tab A then reloads, e.g. after a 409).
const ORIGINAL = 'Original defence.';
const FROM_TAB_B = 'Defence edited in tab B.';

describe('untouched tab', () => {
  it('shows the newer saved text after a refresh, with nothing to save', () => {
    const tabA = syncWithServer(initialDraft(ORIGINAL), FROM_TAB_B);

    expect(tabA.draft).toBe(FROM_TAB_B);
    expect(isDirty(tabA)).toBe(false);
    expect(hasConflict(tabA)).toBe(false);
    expect(canSave(tabA)).toBe(false);
  });
});

describe('dirty tab', () => {
  const edited = editDraft(initialDraft(ORIGINAL), 'My local edit.');

  it('keeps the merchant text and flags the newer version instead of replacing it', () => {
    const tabA = syncWithServer(edited, FROM_TAB_B);

    expect(tabA.draft).toBe('My local edit.');
    expect(hasConflict(tabA)).toBe(true);
    expect(tabA.newerServerText).toBe(FROM_TAB_B);
  });

  it('cannot save over the newer version until the merchant chooses', () => {
    const tabA = syncWithServer(edited, FROM_TAB_B);

    expect(canSave(tabA)).toBe(false);
  });

  it('can take the newer version, dropping the local edit', () => {
    const tabA = takeNewerVersion(syncWithServer(edited, FROM_TAB_B));

    expect(tabA.draft).toBe(FROM_TAB_B);
    expect(isDirty(tabA)).toBe(false);
    expect(hasConflict(tabA)).toBe(false);
  });

  it('can keep the local edit, which then saves deliberately over the newer version', () => {
    const tabA = keepMyText(syncWithServer(edited, FROM_TAB_B));

    expect(tabA.draft).toBe('My local edit.');
    expect(hasConflict(tabA)).toBe(false);
    expect(canSave(tabA)).toBe(true);
  });

  it('raises a new conflict if the server changes again after keeping the edit', () => {
    const kept = keepMyText(syncWithServer(edited, FROM_TAB_B));
    const tabA = syncWithServer(kept, 'A third version from tab C.');

    expect(hasConflict(tabA)).toBe(true);
    expect(tabA.draft).toBe('My local edit.');
  });
});

describe('own saves are not conflicts', () => {
  it('adopts our own save quietly', () => {
    const saving = markSaving(editDraft(initialDraft(ORIGINAL), 'Revised.'), 'Revised.');
    const tabA = syncWithServer(saving, 'Revised.');

    expect(tabA.draft).toBe('Revised.');
    expect(isDirty(tabA)).toBe(false);
    expect(hasConflict(tabA)).toBe(false);
  });

  it('keeps text typed after pressing save, without calling it a conflict', () => {
    const saving = markSaving(editDraft(initialDraft(ORIGINAL), 'Revised.'), 'Revised.');
    const typedMore = editDraft(saving, 'Revised. Plus more.');
    const tabA = syncWithServer(typedMore, 'Revised.');

    expect(tabA.draft).toBe('Revised. Plus more.');
    expect(hasConflict(tabA)).toBe(false);
    expect(isDirty(tabA)).toBe(true);
  });

  it('treats an identical edit made elsewhere as already saved', () => {
    const tabA = syncWithServer(editDraft(initialDraft(ORIGINAL), FROM_TAB_B), FROM_TAB_B);

    expect(isDirty(tabA)).toBe(false);
    expect(hasConflict(tabA)).toBe(false);
  });
});

describe('other rules', () => {
  it('leaves state untouched when the server text has not changed', () => {
    const state = editDraft(initialDraft(ORIGINAL), 'Edit.');

    expect(syncWithServer(state, ORIGINAL)).toBe(state);
  });

  it('discarding changes returns to the latest saved text', () => {
    const tabA = discardChanges(editDraft(initialDraft(ORIGINAL), 'Edit.'));

    expect(tabA.draft).toBe(ORIGINAL);
    expect(isDirty(tabA)).toBe(false);
  });

  it('never allows saving blank text', () => {
    expect(canSave(editDraft(initialDraft(ORIGINAL), '   '))).toBe(false);
  });
});
