// Copyright (c) 2022 NetEase, Inc. All rights reserved.
// Use of this source code is governed by a MIT license that can be
// found in the LICENSE file.

package com.netease.yunxin.kit.conversationkit.ui.view;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import com.netease.yunxin.kit.common.utils.SizeUtils;
import com.netease.yunxin.kit.conversationkit.ui.R;
import com.netease.yunxin.kit.conversationkit.ui.model.ConversationGroupBean;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ConversationGroupBar extends LinearLayout {

  public interface OnGroupClickListener {
    void onGroupClick(ConversationGroupBean group);

    void onSettingClick();
  }

  private final LinearLayout container;
  private final HorizontalScrollView scrollView;
  private final ImageView settingView;
  private int backgroundColorRes = R.color.color_conversation_divider;
  private boolean funStyle;
  private OnGroupClickListener listener;
  private String selectedId = ConversationGroupBean.ID_ALL;
  private List<ConversationGroupBean> groups = new ArrayList<>();
  // groupId → tab View：选中/未读数变化时就地刷新，避免重建导致横向滚动位置丢失
  private final Map<String, TextView> tabViews = new HashMap<>();
  // 视图未完成布局时暂存的横向偏移（吸顶层刚显示时使用）
  private int pendingScrollOffset = -1;

  public ConversationGroupBar(Context context) {
    super(context);
    setOrientation(HORIZONTAL);
    setGravity(Gravity.CENTER_VERTICAL);
    scrollView = new HorizontalScrollView(context);
    scrollView.setHorizontalScrollBarEnabled(false);
    scrollView.setFillViewport(false);
    container = new LinearLayout(context);
    container.setOrientation(LinearLayout.HORIZONTAL);
    container.setGravity(Gravity.CENTER_VERTICAL);
    container.setPadding(
        SizeUtils.dp2px(12), SizeUtils.dp2px(8), SizeUtils.dp2px(8), SizeUtils.dp2px(8));
    scrollView.addView(
        container,
        new HorizontalScrollView.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
    LayoutParams scrollParams = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
    scrollParams.rightMargin = SizeUtils.dp2px(16);
    addView(scrollView, scrollParams);
    settingView = createSettingView();
    addView(
        settingView, new LayoutParams(SizeUtils.dp2px(44), ViewGroup.LayoutParams.MATCH_PARENT));
    applyBackgroundColor();
  }

  public void setOnGroupClickListener(OnGroupClickListener listener) {
    this.listener = listener;
  }

  public void setBackgroundColorRes(int backgroundColorRes) {
    this.backgroundColorRes = backgroundColorRes;
    applyBackgroundColor();
  }

  public void setFunStyle(boolean funStyle) {
    if (this.funStyle == funStyle) {
      return;
    }
    this.funStyle = funStyle;
    render();
  }

  private void applyBackgroundColor() {
    setBackgroundColor(ContextCompat.getColor(getContext(), backgroundColorRes));
    if (scrollView != null) {
      scrollView.setBackgroundColor(ContextCompat.getColor(getContext(), backgroundColorRes));
    }
    if (container != null) {
      container.setBackgroundColor(ContextCompat.getColor(getContext(), backgroundColorRes));
    }
    if (settingView != null) {
      settingView.setBackgroundColor(ContextCompat.getColor(getContext(), backgroundColorRes));
    }
  }

  public void setSelectedId(String selectedId) {
    if (TextUtils.equals(this.selectedId, selectedId)) {
      return;
    }
    String previousId = this.selectedId;
    this.selectedId = selectedId;
    updateSelectionStyle(previousId, selectedId);
  }

  public void setGroups(List<ConversationGroupBean> groups) {
    List<ConversationGroupBean> safeGroups = groups == null ? new ArrayList<>() : groups;
    if (isSameGroups(this.groups, safeGroups)) {
      return;
    }
    this.groups = new ArrayList<>(safeGroups);
    render();
  }

  public void setGroupsAndSelected(List<ConversationGroupBean> groups, String selectedId) {
    List<ConversationGroupBean> safeGroups = groups == null ? new ArrayList<>() : groups;
    boolean groupsChanged = !isSameGroups(this.groups, safeGroups);
    boolean selectedChanged = !TextUtils.equals(this.selectedId, selectedId);
    if (!groupsChanged && !selectedChanged) {
      return;
    }
    String previousId = this.selectedId;
    this.groups = new ArrayList<>(safeGroups);
    this.selectedId = selectedId;
    if (groupsChanged) {
      render();
      return;
    }
    updateSelectionStyle(previousId, selectedId);
  }

  private void render() {
    List<ConversationGroupBean> visibleGroups = new ArrayList<>();
    for (ConversationGroupBean group : groups) {
      if (group != null && group.isVisible()) {
        visibleGroups.add(group);
      }
    }
    if (isSameTabSequence(visibleGroups)) {
      // tab 顺序没变（常见于未读数刷新）：只更新文案与选中样式，视图与滚动位置保持不动
      for (ConversationGroupBean group : visibleGroups) {
        TextView tab = tabViews.get(group.getId());
        if (tab != null) {
          tab.setText(buildTitle(group));
          applyTabStyle(tab, group.getId().equals(selectedId));
        }
      }
      return;
    }
    int preservedScrollX = scrollView == null ? 0 : scrollView.getScrollX();
    container.removeAllViews();
    tabViews.clear();
    for (ConversationGroupBean group : visibleGroups) {
      TextView groupView = createGroupView(group);
      container.addView(groupView);
      tabViews.put(group.getId(), groupView);
    }
    // tab 有增删/换序时才重建，重建后恢复原滚动位置
    if (scrollView != null) {
      scrollView.post(() -> scrollView.scrollTo(preservedScrollX, 0));
    }
  }

  /** tab 数量与顺序是否与当前视图完全一致 */
  private boolean isSameTabSequence(List<ConversationGroupBean> visibleGroups) {
    if (tabViews.size() != visibleGroups.size()) {
      return false;
    }
    for (int index = 0; index < visibleGroups.size(); index++) {
      TextView tab = tabViews.get(visibleGroups.get(index).getId());
      if (tab == null || container.getChildAt(index) != tab) {
        return false;
      }
    }
    return true;
  }

  private TextView createGroupView(ConversationGroupBean group) {
    TextView view = new TextView(getContext());
    view.setGravity(Gravity.CENTER);
    view.setSingleLine(true);
    view.setText(buildTitle(group));
    view.setTextSize(14);
    applyTabStyle(view, group.getId().equals(selectedId));
    int horizontal = SizeUtils.dp2px(8);
    view.setPadding(horizontal, SizeUtils.dp2px(6), horizontal, SizeUtils.dp2px(6));
    LinearLayout.LayoutParams params =
        new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, SizeUtils.dp2px(34));
    params.rightMargin = SizeUtils.dp2px(2);
    view.setLayoutParams(params);
    view.setOnClickListener(
        v -> {
          String previousId = selectedId;
          selectedId = group.getId();
          if (listener != null) {
            listener.onGroupClick(group);
          }
          // 只刷新新旧 tab 的选中样式，tab 列表与滚动位置保持不动
          updateSelectionStyle(previousId, selectedId);
        });
    return view;
  }

  /** 按当前选中状态刷新单个 tab 的样式（粗体/颜色/选中背景） */
  private void applyTabStyle(TextView view, boolean selected) {
    if (view == null) {
      return;
    }
    view.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
    view.setTextColor(
        ContextCompat.getColor(
            getContext(),
            selected ? getSelectedTextColorRes() : R.color.color_conversation_primary_text));
    view.setBackgroundResource(
        selected ? R.drawable.conversation_group_tab_selected_bg : android.R.color.transparent);
  }

  /** 只刷新新旧两个 tab 的选中样式，不重建视图 */
  private void updateSelectionStyle(String previousId, String currentId) {
    TextView previousTab = TextUtils.isEmpty(previousId) ? null : tabViews.get(previousId);
    TextView currentTab = TextUtils.isEmpty(currentId) ? null : tabViews.get(currentId);
    if (previousTab != null && !TextUtils.equals(previousId, currentId)) {
      applyTabStyle(previousTab, false);
    }
    if (currentTab != null) {
      applyTabStyle(currentTab, true);
    }
  }

  /** 当前 tab 条的横向滚动偏移（用于吸顶层与列表内分组栏同步位置） */
  public int getScrollOffset() {
    return scrollView == null ? 0 : scrollView.getScrollX();
  }

  /** 设置 tab 条横向滚动偏移（用于吸顶层与列表内分组栏同步位置） */
  public void setScrollOffset(int offset) {
    if (scrollView == null || offset < 0) {
      return;
    }
    if (scrollView.getWidth() > 0 && isShown()) {
      scrollView.scrollTo(offset, 0);
      return;
    }
    // 视图还未完成布局（刚由 GONE 变 VISIBLE）时先记下，布局完成后再应用
    pendingScrollOffset = offset;
  }

  @Override
  protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
    super.onLayout(changed, left, top, right, bottom);
    if (pendingScrollOffset >= 0 && scrollView != null && scrollView.getWidth() > 0) {
      scrollView.scrollTo(pendingScrollOffset, 0);
      pendingScrollOffset = -1;
    }
  }

  private int getSelectedTextColorRes() {
    return funStyle
        ? R.color.fun_conversation_group_primary
        : R.color.color_conversation_group_primary;
  }

  private boolean isSameGroups(
      List<ConversationGroupBean> oldGroups, List<ConversationGroupBean> newGroups) {
    if (oldGroups == newGroups) {
      return true;
    }
    if (oldGroups == null || newGroups == null || oldGroups.size() != newGroups.size()) {
      return false;
    }
    for (int index = 0; index < oldGroups.size(); index++) {
      ConversationGroupBean oldGroup = oldGroups.get(index);
      ConversationGroupBean newGroup = newGroups.get(index);
      if (oldGroup == null || newGroup == null) {
        if (oldGroup != newGroup) {
          return false;
        }
        continue;
      }
      if (!TextUtils.equals(oldGroup.getId(), newGroup.getId())
          || oldGroup.getType() != newGroup.getType()
          || !TextUtils.equals(oldGroup.getName(), newGroup.getName())
          || oldGroup.isVisible() != newGroup.isVisible()
          || oldGroup.getSortOrder() != newGroup.getSortOrder()
          || oldGroup.getUnreadOrCount() != newGroup.getUnreadOrCount()) {
        return false;
      }
    }
    return true;
  }

  private ImageView createSettingView() {
    ImageView view = new ImageView(getContext());
    view.setScaleType(ImageView.ScaleType.CENTER);
    view.setImageResource(R.drawable.ic_conversation_group_manager);
    view.setPadding(0, 0, SizeUtils.dp2px(20), 0);
    view.setOnClickListener(
        v -> {
          if (listener != null) {
            listener.onSettingClick();
          }
        });
    return view;
  }

  private String buildTitle(ConversationGroupBean group) {
    if (group.getUnreadOrCount() > 0) {
      String count =
          group.getUnreadOrCount() > 99 ? "99+" : String.valueOf(group.getUnreadOrCount());
      return group.getName() + "(" + count + ")";
    }
    return group.getName();
  }
}
