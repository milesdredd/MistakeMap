package com.mistakemap.analytics;

public interface MisconceptionAggregateProjection {

    String getMisconceptionKey();

    String getLabel();

    String getTopic();

    String getExam();

    long getAffectedStudentCount();

    long getConfirmedRecordCount();
}
