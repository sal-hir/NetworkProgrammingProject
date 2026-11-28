package com.quizgame.common;

/**
 * Immutable representation of a multiple-choice trivia question.
 */
public final class Question {

    private final String prompt;
    private final String optionA;
    private final String optionB;
    private final String optionC;
    private final String optionD;
    private final String correctOption;
    private final String explanation;

    /**
     * Constructs a Question with four answer options and the correct choice letter.
     */
    public Question(
            String prompt,
            String optionA,
            String optionB,
            String optionC,
            String optionD,
            String correctOption,
            String explanation) {
        this.prompt = prompt;
        this.optionA = optionA;
        this.optionB = optionB;
        this.optionC = optionC;
        this.optionD = optionD;
        this.correctOption = correctOption == null ? "" : correctOption.trim().toUpperCase();
        this.explanation = explanation;
    }

    public String getPrompt() {
        return prompt;
    }

    public String getOptionA() {
        return optionA;
    }

    public String getOptionB() {
        return optionB;
    }

    public String getOptionC() {
        return optionC;
    }

    public String getOptionD() {
        return optionD;
    }

    public String getCorrectOption() {
        return correctOption;
    }

    public String getExplanation() {
        return explanation;
    }

    /**
     * Evaluates whether the submitted option letter matches the correct answer.
     */
    public boolean isCorrect(String choice) {
        if (choice == null) {
            return false;
        }
        return correctOption.equalsIgnoreCase(choice.trim());
    }
}
