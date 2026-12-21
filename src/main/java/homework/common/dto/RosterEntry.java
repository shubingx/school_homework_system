package homework.common.dto;

import homework.common.model.Grade;
import homework.common.model.Submission;

/** 教師看到的繳交名單中的一位學生（未繳交時 submission 為 null，未評分時 grade 為 null） */
public class RosterEntry {
    public String studentId;
    public String studentName;
    public Submission submission;
    public Grade grade;
}
