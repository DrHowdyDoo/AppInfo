package com.drhowdydoo.appinfo.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class StringCount {

    @Nullable
    private CharSequence text;
    private int count;

    public StringCount(@Nullable CharSequence text, int count) {
        this.text = text;
        this.count = count;
    }

    public StringCount(@Nullable CharSequence text) {
        this.text = text;
        this.count = 0;
    }

    @NonNull
    public CharSequence getText() {
        return text == null ? "" : text;
    }

    @NonNull
    public String getPlainText() {
        return text == null ? "" : text.toString();
    }

    public void setText(@Nullable CharSequence text) {
        this.text = text;
    }

    public boolean isValueEmpty() {
        return text == null || text.length() == 0;
    }

    public int getCount() {
        return count;
    }

    public void setCount(int count) {
        this.count = count;
    }
}