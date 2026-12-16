package com.hafiz.disputeresolver.dto;

import jakarta.validation.constraints.NotBlank;

// expectedDefenceText: the saved text this edit was based on ("" if there was none). When
// given, the save only goes through if the defence is still exactly that - otherwise it was
// changed elsewhere (e.g. another tab) and saving would silently overwrite it, so the server
// answers 409 instead. Omitted (null) = unconditional save, as before.
public record SaveDefenceRequest(@NotBlank String defenceText, String expectedDefenceText) {
}
