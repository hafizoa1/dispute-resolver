package com.hafiz.disputeresolver.dto;

import java.util.List;

// What happened to an incoming dispute notice (M05B).
// CREATED:  new provider case ID (or none), a new case was recorded.
// REPLAYED: same provider case ID, same details; the existing case is returned unchanged.
// CONFLICT: same provider case ID, materially different details; the existing case is
//           flagged, not overwritten.
public record NoticeIntake(Outcome outcome, DisputeResponse dispute, List<String> differences) {

    public enum Outcome { CREATED, REPLAYED, CONFLICT }
}
