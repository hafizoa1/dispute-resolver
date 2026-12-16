// State of the defence editor relative to the saved (server) text. Pure functions, so the
// recovery rules can be tested without a browser.
//
// The problem it solves: the editor used to hold whatever text it started with. When the
// defence was changed elsewhere (another tab) and the case reloaded, an untouched editor
// still showed the old text and offered to save it as if the merchant had changed it.
//
// Rules when newer server text arrives:
// - untouched editor  -> show the newer text (nothing of the merchant's is lost)
// - our own save      -> adopt it quietly, keeping anything typed since
// - edited editor     -> keep the merchant's text, flag the newer version, and block saving
//                        until they explicitly choose: take the newer text, or keep theirs.

export interface DefenceDraft {
  draft: string;                  // what's in the editor
  base: string;                   // server text the draft was started from / reconciled with
  serverSeen: string;             // latest server text this state has accounted for
  newerServerText: string | null; // set while an edited draft conflicts with newer server text
  savingText: string | null;      // text we sent to be saved, so its arrival isn't a conflict
}

export function initialDraft(serverText: string): DefenceDraft {
  return { draft: serverText, base: serverText, serverSeen: serverText, newerServerText: null, savingText: null };
}

export function syncWithServer(state: DefenceDraft, serverText: string): DefenceDraft {
  const { draft, base, serverSeen, savingText } = state;
  if (serverText === serverSeen) {
    return state;
  }
  if (draft === base || draft === serverText) {
    return initialDraft(serverText);
  }
  if (serverText === savingText) {
    return { draft, base: serverText, serverSeen: serverText, newerServerText: null, savingText: null };
  }
  return { ...state, serverSeen: serverText, newerServerText: serverText };
}

export function editDraft(state: DefenceDraft, text: string): DefenceDraft {
  return { ...state, draft: text };
}

export function markSaving(state: DefenceDraft, text: string): DefenceDraft {
  return { ...state, savingText: text };
}

export function discardChanges(state: DefenceDraft): DefenceDraft {
  return initialDraft(state.serverSeen);
}

// Conflict choice: replace my edit with the newer saved text.
export function takeNewerVersion(state: DefenceDraft): DefenceDraft {
  return initialDraft(state.serverSeen);
}

// Conflict choice: keep my edit. It now counts as an edit of the newer version, so saving
// it deliberately replaces that version.
export function keepMyText(state: DefenceDraft): DefenceDraft {
  return { ...state, base: state.serverSeen, newerServerText: null };
}

export function hasConflict(state: DefenceDraft): boolean {
  return state.newerServerText !== null;
}

export function isDirty(state: DefenceDraft): boolean {
  return state.draft !== state.serverSeen;
}

// Saving is only allowed for a real, non-blank change, and never while a conflict is open.
export function canSave(state: DefenceDraft): boolean {
  return isDirty(state) && !hasConflict(state) && state.draft.trim() !== '';
}
