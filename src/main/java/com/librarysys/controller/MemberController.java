package com.librarysys.controller;

import com.librarysys.model.entity.Member;
import com.librarysys.service.MemberService;
import com.librarysys.util.TaskExecutor;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Controller for the Members screen. Mirrors {@link BookController}: no Swing
 * code, no SQL, all work off the event dispatch thread.
 */
public class MemberController {

    private final MemberService memberService;
    private final TaskExecutor executor = TaskExecutor.getInstance();

    public MemberController(MemberService memberService) {
        this.memberService = Objects.requireNonNull(memberService, "memberService");
    }

    public void loadAll(Consumer<List<Member>> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(memberService::findAll, onSuccess, onError);
    }

    public void search(String keyword, Consumer<List<Member>> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(() -> memberService.search(keyword), onSuccess, onError);
    }

    public void addMember(Member member, Consumer<Member> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(() -> memberService.addMember(member), onSuccess, onError);
    }

    public void updateMember(Member member, Consumer<Member> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(() -> memberService.updateMember(member), onSuccess, onError);
    }

    public void deleteMember(int memberId, Runnable onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(() -> {
            memberService.deleteMember(memberId);
            return null;
        }, ignored -> onSuccess.run(), onError);
    }

    /** Offers the next membership number in sequence when the form is cleared. */
    public void suggestMembershipNumber(Consumer<String> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(memberService::suggestMembershipNumber, onSuccess, onError);
    }
}
