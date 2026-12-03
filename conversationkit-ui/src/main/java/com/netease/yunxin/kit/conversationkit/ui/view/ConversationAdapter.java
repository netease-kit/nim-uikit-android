// Copyright (c) 2022 NetEase, Inc. All rights reserved.
// Use of this source code is governed by a MIT license that can be
// found in the LICENSE file.

package com.netease.yunxin.kit.conversationkit.ui.view;

import static com.netease.yunxin.kit.conversationkit.ui.common.ConversationConstant.LIB_TAG;

import android.text.TextUtils;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ListUpdateCallback;
import androidx.recyclerview.widget.RecyclerView;
import com.netease.yunxin.kit.alog.ALog;
import com.netease.yunxin.kit.chatkit.IMKitConfigCenter;
import com.netease.yunxin.kit.chatkit.OnlineStatusManager;
import com.netease.yunxin.kit.common.ui.viewholder.BaseViewHolder;
import com.netease.yunxin.kit.common.ui.viewholder.ViewHolderClickListener;
import com.netease.yunxin.kit.conversationkit.ui.ConversationKitClient;
import com.netease.yunxin.kit.conversationkit.ui.IConversationFactory;
import com.netease.yunxin.kit.conversationkit.ui.common.ConversationHelper;
import com.netease.yunxin.kit.conversationkit.ui.fun.FunViewHolderFactory;
import com.netease.yunxin.kit.conversationkit.ui.model.ConversationBean;
import com.netease.yunxin.kit.conversationkit.ui.model.ConversationGroupBean;
import com.netease.yunxin.kit.conversationkit.ui.model.ConversationHeaderBean;
import com.netease.yunxin.kit.conversationkit.ui.normal.ViewHolderFactory;
import com.netease.yunxin.kit.conversationkit.ui.page.DefaultViewHolderFactory;
import com.netease.yunxin.kit.corekit.im2.utils.RouterConstant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** 会话列表适配器 */
public class ConversationAdapter extends RecyclerView.Adapter<BaseViewHolder> {

  private static final int VIEW_TYPE_CONVERSATION_GROUP_BAR = -10001;
  private final String TAG = "ConversationAdapter";
  // 默认使用默认的viewHolder工厂,用于创建viewHolder
  private IConversationFactory viewHolderFactory = new DefaultViewHolderFactory();
  // 会话列表数据
  private final List<ConversationBean> conversationList = new ArrayList<>();
  private final List<ConversationHeaderBean> conversationHeaderList = new ArrayList<>();
  private final List<ConversationGroupBean> conversationGroupList = new ArrayList<>();
  private String selectedGroupId = ConversationGroupBean.ID_ALL;
  private ConversationGroupBar.OnGroupClickListener groupClickListener;
  private boolean conversationGroupBarFunStyle;
  // 当前处于绑定状态的分组栏 holder：选中态/未读数变化时直接更新，避免整项刷新动画
  private ConversationGroupBarViewHolder groupBarViewHolder;
  // 数据比较器
  private Comparator<ConversationBean> dataComparator;
  // 点击事件监听
  private ViewHolderClickListener clickListener;
  // 是否显示
  private boolean isShow = true;
  private boolean pendingRefreshWhenShown;
  // 布局管理器,用于滚动到指定位置和获取第一个可见位置
  private final LinearLayoutManager layoutManager;
  // 内容比较器：宿主使用自定义 item 视图且渲染了额外状态时，可通过 setter 覆盖默认比较口径
  private Comparator<ConversationBean> contentComparator;

  public ConversationAdapter(LinearLayoutManager layoutManager) {
    this.layoutManager = layoutManager;
  }

  public void setContentComparator(Comparator<ConversationBean> comparator) {
    this.contentComparator = comparator;
  }

  // 设置数据：内容变化走增量刷新，避免整表重绑导致滚动位置与动画丢失
  public void setData(List<ConversationBean> data) {
    List<ConversationBean> next = new ArrayList<>();
    if (data != null) {
      next.addAll(data);
    }
    if (!isShow || conversationList.isEmpty() || next.isEmpty()) {
      conversationList.clear();
      conversationList.addAll(next);
      refreshDataSet();
      return;
    }
    DiffUtil.DiffResult diff =
        DiffUtil.calculateDiff(new ConversationDiff(new ArrayList<>(conversationList), next), true);
    conversationList.clear();
    conversationList.addAll(next);
    dispatchDiff(diff, getContentStartPosition());
  }

  private void dispatchDiff(DiffUtil.DiffResult diff, final int offset) {
    diff.dispatchUpdatesTo(
        new ListUpdateCallback() {
          @Override
          public void onInserted(int position, int count) {
            notifyItemRangeInserted(offset + position, count);
          }

          @Override
          public void onRemoved(int position, int count) {
            notifyItemRangeRemoved(offset + position, count);
          }

          @Override
          public void onMoved(int fromPosition, int toPosition) {
            notifyItemMoved(offset + fromPosition, offset + toPosition);
          }

          @Override
          public void onChanged(int position, int count, Object payload) {
            notifyItemRangeChanged(offset + position, count, payload);
          }
        });
  }

  /**
   * 会话内容 Diff。比较口径 = item 视图实际渲染的字段 + 影响渲染的外部状态（未读/免打扰/置顶/@标记等）。 宿主若替换了自定义 item 视图并渲染额外状态，需通过
   * {@link #setContentComparator(Comparator)} 覆盖。
   */
  private class ConversationDiff extends DiffUtil.Callback {
    private final List<ConversationBean> oldList;
    private final List<ConversationBean> newList;

    ConversationDiff(List<ConversationBean> oldList, List<ConversationBean> newList) {
      this.oldList = oldList;
      this.newList = newList;
    }

    @Override
    public int getOldListSize() {
      return oldList.size();
    }

    @Override
    public int getNewListSize() {
      return newList.size();
    }

    @Override
    public boolean areItemsTheSame(int oldPos, int newPos) {
      return TextUtils.equals(
          oldList.get(oldPos).getConversationId(), newList.get(newPos).getConversationId());
    }

    @Override
    public boolean areContentsTheSame(int oldPos, int newPos) {
      ConversationBean a = oldList.get(oldPos);
      ConversationBean b = newList.get(newPos);
      if (contentComparator != null) {
        return contentComparator.compare(a, b) == 0;
      }
      if (hasCustomConversationContent()) {
        return false;
      }
      // 宿主自定义 item 视图时无法枚举其渲染字段 → 保守处理：一律按"内容已变"重绑，避免漏刷新
      if (!isBuiltinFactory()) {
        return false;
      }
      return Objects.equals(a.getConversationName(), b.getConversationName())
          && Objects.equals(a.getConversationAvatar(), b.getConversationAvatar())
          && Objects.equals(a.getAvatarName(), b.getAvatarName())
          && Objects.equals(avatarOf(a), avatarOf(b))
          && effectiveStickTopOf(a) == effectiveStickTopOf(b)
          && a.getLastMsgTime() == b.getLastMsgTime()
          && unreadOf(a) == unreadOf(b)
          && muteOf(a) == muteOf(b)
          && TextUtils.equals(lastMsgSignatureOf(a), lastMsgSignatureOf(b))
          && ConversationHelper.hasAit(a.getConversationId())
              == ConversationHelper.hasAit(b.getConversationId())
          && onlineOf(a) == onlineOf(b);
    }
  }

  private static boolean hasCustomConversationContent() {
    return ConversationKitClient.getConversationUIConfig() != null
        && ConversationKitClient.getConversationUIConfig().conversationCustom != null;
  }

  private static int unreadOf(ConversationBean bean) {
    return bean.infoData == null ? 0 : bean.infoData.getUnreadCount();
  }

  private static boolean muteOf(ConversationBean bean) {
    return bean.infoData != null && bean.infoData.isMute();
  }

  /** 在线状态由 OnlineStatusManager 缓存驱动，不在 ConversationBean 内，需单独比较 */
  private static boolean onlineOf(ConversationBean bean) {
    return IMKitConfigCenter.getEnableOnlineStatus()
        && OnlineStatusManager.isOnlineSubscribe(bean.getTargetId());
  }

  /** 有效置顶状态：Bean 上保存的是 UI 操作后的结果，为空时回落到 SDK 值（与 holder 的取值方式保持一致） */
  private static boolean effectiveStickTopOf(ConversationBean bean) {
    Boolean stick = bean.isStickTop();
    if (stick != null) {
      return stick;
    }
    return bean.infoData != null && bean.infoData.isStickTop();
  }

  /** 原始头像字段：部分 holder 直接用 infoData.getAvatar() 渲染 */
  private static String avatarOf(ConversationBean bean) {
    return bean.infoData == null ? "" : bean.infoData.getAvatar();
  }

  /**
   * 末条消息签名：clientId 相同也可能发生内容变化（撤回、编辑、发送态变化）， 故把文本、类型、撤回态、发送态一起纳入比较，与 getConversationText 的渲染输入对齐。
   */
  private static String lastMsgSignatureOf(ConversationBean bean) {
    if (bean.infoData == null || bean.infoData.getLastMessage() == null) {
      return "";
    }
    // 不声明 SDK 局部变量（避免 UI 模块新增 NIM SDK import，见规范 R1）
    return String.valueOf(
            bean.infoData.getLastMessage().getMessageRefer() == null
                ? ""
                : bean.infoData.getLastMessage().getMessageRefer().getMessageClientId())
        + "|"
        + bean.infoData.getLastMessage().getMessageType()
        + "|"
        + bean.infoData.getLastMessage().getLastMessageState()
        + "|"
        + bean.infoData.getLastMessage().getSendingState()
        + "|"
        + bean.infoData.getLastMessage().getText()
        + "|"
        + String.valueOf(
            bean.infoData.getLastMessage().getAttachment() == null
                ? ""
                : bean.infoData.getLastMessage().getAttachment().getRaw());
  }

  /** 是否为 imkit 内置 item 视图（只有内置视图的渲染字段可以被完整枚举） */
  private boolean isBuiltinFactory() {
    return viewHolderFactory instanceof ViewHolderFactory
        || viewHolderFactory instanceof FunViewHolderFactory
        || viewHolderFactory instanceof DefaultViewHolderFactory;
  }

  public void setHeaderData(List<ConversationHeaderBean> data) {
    conversationHeaderList.clear();
    if (data != null) {
      conversationHeaderList.addAll(data);
    }
    refreshDataSet();
  }

  public void setConversationGroups(
      List<ConversationGroupBean> groups,
      String selectedGroupId,
      ConversationGroupBar.OnGroupClickListener listener) {
    int oldGroupBarPosition = getGroupBarPosition();
    boolean hadGroupBar = hasGroupBar();
    boolean groupsChanged = !isSameGroups(conversationGroupList, groups);
    boolean selectedChanged = !TextUtils.equals(this.selectedGroupId, selectedGroupId);
    conversationGroupList.clear();
    if (groups != null) {
      conversationGroupList.addAll(groups);
    }
    this.selectedGroupId = selectedGroupId;
    groupClickListener = listener;
    boolean hasGroupBar = hasGroupBar();
    if (hadGroupBar != hasGroupBar || oldGroupBarPosition != getGroupBarPosition()) {
      refreshDataSet();
    } else if (hasGroupBar && (groupsChanged || selectedChanged)) {
      // 直接更新已绑定的分组栏，不发起 notifyItemChanged（会触发默认的变更动画，看起来像"刷新"）
      bindGroupBar();
    }
  }

  public void setSelectedGroupId(String selectedGroupId) {
    this.selectedGroupId = selectedGroupId;
    if (hasGroupBar()) {
      bindGroupBar();
    }
  }

  /** 列表内分组栏的横向偏移；未绑定（已滑出屏幕）时返回 -1 */
  public int getGroupBarScrollOffset() {
    return groupBarViewHolder == null ? -1 : groupBarViewHolder.groupBar.getScrollOffset();
  }

  /** 同步列表内分组栏的横向偏移（不在屏幕上时忽略，下次绑定会取默认位置） */
  public void setGroupBarScrollOffset(int offset) {
    if (groupBarViewHolder != null && offset >= 0) {
      groupBarViewHolder.groupBar.setScrollOffset(offset);
    }
  }

  private void bindGroupBar() {
    if (groupBarViewHolder != null) {
      groupBarViewHolder.bind(
          conversationGroupList, selectedGroupId, groupClickListener, conversationGroupBarFunStyle);
    }
  }

  public void setShowTag(boolean show) {
    isShow = show;
    if (show && pendingRefreshWhenShown) {
      pendingRefreshWhenShown = false;
      notifyDataSetChanged();
    }
  }

  public void refreshConversations() {
    refreshDataSet();
  }

  /** add data to list forward */
  public void addForwardData(List<ConversationBean> data) {
    if (data != null) {
      conversationList.addAll(0, data);
    }
  }

  // 添加数据，将新数据添加到原有数据的末尾
  public void appendData(List<ConversationBean> data) {
    if (data != null) {
      for (ConversationBean bean : data) {
        ALog.d(LIB_TAG, TAG, "appendData" + bean.getConversationId());
        int insertIndex = searchComparatorIndex(bean, false);
        conversationList.add(insertIndex, bean);
        if (isShow) {
          int listIndex = insertIndex + getContentStartPosition();
          notifyItemInserted(listIndex);
        } else {
          pendingRefreshWhenShown = true;
        }
      }
    }
  }

  // 更新数据
  public void update(List<ConversationBean> data) {
    for (int i = 0; data != null && i < data.size(); i++) {
      update(data.get(i));
    }
  }

  // 更新信息
  public void updateItem(List<String> idList) {
    for (String id : idList) {
      for (int j = 0; j < conversationList.size(); j++) {
        if (TextUtils.equals(conversationList.get(j).getConversationId(), id)) {
          notifyItemChanged(j + getContentStartPosition());
        }
      }
    }
  }

  public void resetBotConversationRouter(String conversationId) {
    for (int i = 0; i < conversationList.size(); i++) {
      ConversationBean conversation = conversationList.get(i);
      if (TextUtils.equals(conversation.getConversationId(), conversationId)) {
        conversation.router =
            RouterConstant.PATH_FUN_CHAT_BOT_SUB_SESSION_LIST_PAGE.equals(conversation.router)
                ? RouterConstant.PATH_FUN_CHAT_P2P_PAGE
                : RouterConstant.PATH_CHAT_P2P_PAGE;
        notifyItemChanged(i + getContentStartPosition());
        return;
      }
    }
  }

  // 更新数据，如果数据已存在，则更新，不存在则添加
  public void update(ConversationBean data) {
    ALog.d(LIB_TAG, TAG, "update" + data.getConversationId());
    int position = layoutManager.findFirstVisibleItemPosition();
    int removeIndex = -1;
    for (int j = 0; j < conversationList.size(); j++) {
      if (data.equals(conversationList.get(j))) {
        removeIndex = j;
        break;
      }
    }
    boolean addStickTop =
        data.infoData.isStickTop()
            && removeIndex > -1
            && !conversationList.get(removeIndex).infoData.isStickTop();
    ALog.d(LIB_TAG, TAG, "update, removeIndex:" + removeIndex);
    if (removeIndex > -1) {
      conversationList.remove(removeIndex);
      int insertIndex = searchComparatorIndex(data, addStickTop);
      ALog.d(
          LIB_TAG,
          TAG,
          "update, insertIndex:" + insertIndex + "unread:" + data.infoData.getUnreadCount());
      conversationList.add(insertIndex, data);
      refreshDataSet();
    } else {
      int insertIndex = searchComparatorIndex(data, addStickTop);
      conversationList.add(insertIndex, data);
      if (isShow) {
        int listIndex = insertIndex + getContentStartPosition();
        notifyItemInserted(listIndex);
      }
    }
    layoutManager.scrollToPosition(position);
  }

  public List<String> getContentDataID(int start, int end) {
    List<String> result = new ArrayList<>();
    if (start < 0) {
      start = 0;
    }
    for (int index = start; index < getItemCount() && index < end; index++) {
      ConversationBean bean = getData(index);
      if (bean != null && !TextUtils.isEmpty(bean.getConversationId())) {
        result.add(bean.getConversationId());
      }
    }
    return result;
  }

  private int searchComparatorIndex(ConversationBean data, boolean addStickTop) {
    int index = conversationList.size();
    for (int i = 0; i < conversationList.size(); i++) {
      if (dataComparator != null && dataComparator.compare(data, conversationList.get(i)) < 1) {
        index = i;
        break;
      }
    }

    return index;
  }

  public void removeData(List<String> dataList) {
    if (dataList == null || dataList.size() < 1) {
      return;
    }
    for (String data : dataList) {
      int index = -1;
      for (int j = 0; j < conversationList.size(); j++) {
        if (TextUtils.equals(data, conversationList.get(j).getConversationId())) {
          index = j;
          break;
        }
      }
      if (index > -1) {
        index = index + getContentStartPosition();
        removeData(index);
      }
    }
  }

  public void removeAll() {
    conversationList.clear();
    conversationHeaderList.clear();
    refreshDataSet();
  }

  public void removeData(String id) {
    int index = -1;
    for (int j = 0; j < conversationList.size(); j++) {
      if (TextUtils.equals(conversationList.get(j).getConversationId(), id)) {
        index = j;
        break;
      }
    }
    if (index > -1) {
      index = index + getContentStartPosition();
      removeData(index);
    }
  }

  public void removeData(int position) {
    if (position >= 0) {
      if (position < conversationHeaderList.size()) {
        conversationHeaderList.remove(position);
      } else if (position == getGroupBarPosition()) {
        conversationGroupList.clear();
      } else if (position - getContentStartPosition() < conversationList.size()) {
        conversationList.remove(position - getContentStartPosition());
      }
      if (isShow) {
        notifyItemRemoved(position);
      } else {
        pendingRefreshWhenShown = true;
      }
    }
  }

  // 更新@信息
  public void updateAit(List<String> idList) {
    for (String id : idList) {
      for (int j = 0; j < conversationList.size(); j++) {
        if (TextUtils.equals(conversationList.get(j).getConversationId(), id)) {
          notifyItemChanged(j + getContentStartPosition());
        }
      }
    }
  }

  // 添加置顶展示
  public void addStickTop(String id) {
    int index = -1;
    for (int j = 0; j < conversationList.size(); j++) {
      if (TextUtils.equals(conversationList.get(j).getConversationId(), id)) {
        index = j;
        break;
      }
    }
    if (index > -1) {
      conversationList.get(index).setStickTop(true);
      ConversationBean data = conversationList.remove(index);
      int insertIndex = searchComparatorIndex(data, true);
      conversationList.add(insertIndex, data);
      int listIndex = insertIndex + getContentStartPosition();
      int listRemoveIndex = index + getContentStartPosition();
      if (isShow) {
        notifyItemMoved(listRemoveIndex, listIndex);
        notifyItemChanged(listIndex);
      } else {
        pendingRefreshWhenShown = true;
      }
    }
  }

  // 移除置顶展示
  public void removeStickTop(String id) {
    int index = -1;
    for (int j = 0; j < conversationList.size(); j++) {
      if (TextUtils.equals(conversationList.get(j).getConversationId(), id)) {
        index = j;
        break;
      }
    }
    if (index > -1) {
      ConversationBean data = conversationList.remove(index);
      data.setStickTop(false);
      int insertIndex = searchComparatorIndex(data, false);
      conversationList.add(insertIndex, data);
      int listIndex = insertIndex + getContentStartPosition();
      int listRemoveIndex = index + getContentStartPosition();
      if (isShow) {
        notifyItemMoved(listRemoveIndex, listIndex);
        notifyItemChanged(listIndex);
      } else {
        pendingRefreshWhenShown = true;
      }
    }
  }

  public void setViewHolderFactory(IConversationFactory factory) {
    this.viewHolderFactory = factory;
  }

  public void setViewHolderClickListener(ViewHolderClickListener listener) {
    this.clickListener = listener;
  }

  public void setConversationGroupBarFunStyle(boolean funStyle) {
    this.conversationGroupBarFunStyle = funStyle;
    int position = getGroupBarPosition();
    if (position != RecyclerView.NO_POSITION) {
      notifyItemChanged(position);
    }
  }

  public void setComparator(Comparator<ConversationBean> comparator) {
    this.dataComparator = comparator;
  }

  @NonNull
  @Override
  public BaseViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
    BaseViewHolder viewHolder = null;
    if (viewType == VIEW_TYPE_CONVERSATION_GROUP_BAR) {
      viewHolder =
          new ConversationGroupBarViewHolder(new ConversationGroupBar(parent.getContext()));
    } else if (viewHolderFactory != null) {
      viewHolder = viewHolderFactory.createViewHolder(parent, viewType);
    }
    return viewHolder;
  }

  @Override
  public void onBindViewHolder(@NonNull BaseViewHolder holder, int position) {
    if (position == getGroupBarPosition() && holder instanceof ConversationGroupBarViewHolder) {
      groupBarViewHolder = (ConversationGroupBarViewHolder) holder;
      groupBarViewHolder.bind(
          conversationGroupList, selectedGroupId, groupClickListener, conversationGroupBarFunStyle);
    } else {
      holder.onBindData(this.getData(position), position);
      holder.setItemOnClickListener(clickListener);
    }
  }

  @Override
  public void onViewRecycled(@NonNull BaseViewHolder holder) {
    super.onViewRecycled(holder);
    if (holder == groupBarViewHolder) {
      groupBarViewHolder = null;
    }
  }

  @Override
  public int getItemViewType(int position) {
    if (position == getGroupBarPosition()) {
      return VIEW_TYPE_CONVERSATION_GROUP_BAR;
    }
    return viewHolderFactory.getItemViewType(this.getData(position));
  }

  @Override
  public int getItemCount() {
    return conversationList.size() + conversationHeaderList.size() + getGroupBarCount();
  }

  public int getContentCount() {
    return conversationList.size();
  }

  public ConversationBean getData(int index) {
    if (index >= 0 && index < conversationHeaderList.size()) {
      return conversationHeaderList.get(index);
    } else if (index == getGroupBarPosition()) {
      return null;
    } else if (index >= getContentStartPosition()
        && index < conversationList.size() + getContentStartPosition()) {
      return conversationList.get(index - getContentStartPosition());
    }
    return null;
  }

  public List<ConversationBean> getConversationList() {
    return conversationList;
  }

  public boolean hasGroupBar() {
    return !conversationGroupList.isEmpty();
  }

  public int getGroupBarPosition() {
    return hasGroupBar() ? conversationHeaderList.size() : RecyclerView.NO_POSITION;
  }

  private int getGroupBarCount() {
    return hasGroupBar() ? 1 : 0;
  }

  private int getContentStartPosition() {
    return conversationHeaderList.size() + getGroupBarCount();
  }

  private static class ConversationGroupBarViewHolder extends BaseViewHolder<ConversationBean> {
    private final ConversationGroupBar groupBar;

    ConversationGroupBarViewHolder(@NonNull ConversationGroupBar groupBar) {
      super(groupBar);
      this.groupBar = groupBar;
      groupBar.setLayoutParams(
          new RecyclerView.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    void bind(
        List<ConversationGroupBean> groups,
        String selectedGroupId,
        ConversationGroupBar.OnGroupClickListener listener,
        boolean funStyle) {
      groupBar.setFunStyle(funStyle);
      groupBar.setOnGroupClickListener(listener);
      groupBar.setGroupsAndSelected(groups, selectedGroupId);
    }

    @Override
    public void onBindData(ConversationBean data, int position) {}
  }

  private void refreshDataSet() {
    if (isShow) {
      notifyDataSetChanged();
    } else {
      pendingRefreshWhenShown = true;
    }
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
}
