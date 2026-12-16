import { useState } from 'react';
import {
  canSave, discardChanges, editDraft, hasConflict, initialDraft, isDirty, keepMyText, markSaving, syncWithServer,
  takeNewerVersion,
} from './defenceDraft';

// The defence editor's state, kept in step with the saved text from the server.
//
// When the server text changes, the state is adjusted during render (React's recommended
// pattern for "state derived from a changed prop") rather than in an effect, so the
// editor never renders a frame showing out-of-date text as an unsaved change.
export function useDefenceDraft(serverText: string) {
  const [state, setState] = useState(() => initialDraft(serverText));

  let current = state;
  if (state.serverSeen !== serverText) {
    current = syncWithServer(state, serverText);
    setState(current);
  }

  const { draft, base, newerServerText } = current;
  return {
    draft,
    // The saved text this draft started from; sent with every save so the server can refuse
    // a save that would overwrite a newer version.
    baseText: base,
    newerServerText,
    dirty: isDirty(current),
    conflict: hasConflict(current),
    canSave: canSave(current),
    setDraft: (text: string) => setState((previous) => editDraft(previous, text)),
    markSaving: (text: string) => setState((previous) => markSaving(previous, text)),
    discardChanges: () => setState(discardChanges),
    takeNewerVersion: () => setState(takeNewerVersion),
    keepMyText: () => setState(keepMyText),
  };
}

export type DefenceDraftControls = ReturnType<typeof useDefenceDraft>;
