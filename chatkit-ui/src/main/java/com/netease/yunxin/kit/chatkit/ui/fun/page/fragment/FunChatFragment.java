// Copyright (c) 2022 NetEase, Inc. All rights reserved.
// Use of this source code is governed by a MIT license that can be
// found in the LICENSE file.

package com.netease.yunxin.kit.chatkit.ui.fun.page.fragment;

import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.netease.nimlib.sdk.v2.message.enums.V2NIMMessageType;
import com.netease.yunxin.kit.chatkit.model.IMMessageInfo;
import com.netease.yunxin.kit.chatkit.ui.R;
import com.netease.yunxin.kit.chatkit.ui.common.ChatMsgCache;
import com.netease.yunxin.kit.chatkit.ui.common.ChatUtils;
import com.netease.yunxin.kit.chatkit.ui.common.MessageTipsLayoutHelper;
import com.netease.yunxin.kit.chatkit.ui.custom.MultiForwardAttachment;
import com.netease.yunxin.kit.chatkit.ui.databinding.FunChatFragmentBinding;
import com.netease.yunxin.kit.chatkit.ui.dialog.ChatBaseForwardSelectDialog;
import com.netease.yunxin.kit.chatkit.ui.fun.FunChatForwardSelectDialog;
import com.netease.yunxin.kit.chatkit.ui.fun.FunChatMessageForwardConfirmDialog;
import com.netease.yunxin.kit.chatkit.ui.model.ChatMessageBean;
import com.netease.yunxin.kit.chatkit.ui.model.MessageRevokeInfo;
import com.netease.yunxin.kit.chatkit.ui.page.fragment.ChatBaseFragment;
import com.netease.yunxin.kit.chatkit.ui.view.input.ActionConstants;
import com.netease.yunxin.kit.chatkit.ui.view.message.ChatMessageListView;
import com.netease.yunxin.kit.common.ui.viewmodel.FetchResult;
import com.netease.yunxin.kit.common.utils.NetworkUtils;
import com.netease.yunxin.kit.corekit.im2.IMKitClient;
import com.netease.yunxin.kit.corekit.im2.utils.RouterConstant;
import com.netease.yunxin.kit.corekit.route.XKitRouter;
import java.util.ArrayList;
import java.util.List;

/** Fun皮肤聊天界面Fragment，继承自ChatBaseFragment Fun皮肤下的差异化UI在这里实现，基础功能在父类中实现 */
public abstract class FunChatFragment extends ChatBaseFragment {

  private static final String TAG = "FunChatFragment";
  FunChatFragmentBinding viewBinding;

  private List<ChatMessageBean> lastMessageList = new ArrayList<>();

  /** 用于收到新消息后延迟执行"追加消息并滚动到底部"的 Handler，防止短时间大量消息导致滚动逻辑错乱 */
  private final Handler scrollHandler = new Handler(Looper.getMainLooper());

  /** 待追加的消息缓冲区，由 Handler 统一批量处理 */
  private final List<ChatMessageBean> pendingMessages = new ArrayList<>();

  /** 延迟时间（ms），在此时间窗口内收到的消息会被合并为一次追加+滚动操作 */
  private static final long SCROLL_DEBOUNCE_MS = 100;

  /** 标记 Handler 中当前是否有待执行的防抖任务（即用户当时处于列表底部） */
  private boolean hasPendingScrollTask = false;

  /** 执行追加消息并滚动到底部的 Runnable */
  private final Runnable appendAndScrollRunnable =
      () -> {
        hasPendingScrollTask = false;
        if (pendingMessages.isEmpty()) return;
        List<ChatMessageBean> batch = new ArrayList<>(pendingMessages);
        pendingMessages.clear();
        chatView.appendMessageList(batch, true);
      };

  @Override
  public View initViewAndGetRootView(
      @NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
    viewBinding = FunChatFragmentBinding.inflate(inflater, container, false);
    chatView = viewBinding.chatView;
    viewBinding.earliestUnreadTipsLayout.setOnClickListener(v -> onEarliestUnreadEntryClick());
    MessageTipsLayoutHelper.bindToMessageArea(
        viewBinding.messageTipsLayout,
        viewBinding.chatView,
        viewBinding.chatView.getChatBodyLayout());
    chatView.getTitleBar().getTitleTextView().setEllipsize(TextUtils.TruncateAt.MIDDLE);
    chatView
        .getMessageListView()
        .addOnListViewEventListener(
            new ChatMessageListView.OnListViewEventListener() {
              @Override
              public void onListViewStartScroll() {}

              @Override
              public void onListViewTouched() {}

              @Override
              public void onListViewScrolling() {}

              @Override
              public void onListViewScrollEnd() {
                if (!lastMessageList.isEmpty()) {
                  ChatMessageBean lastMessage =
                      chatView.getMessageListView().getLastCompletelyVisibleMessage();
                  if (lastMessage != null
                      && lastMessage.getCreateTime() >= lastMessageList.get(0).getCreateTime()) {
                    lastMessageList.clear();
                  }
                }
                if (!chatView.getMessageListView().hasMoreNewerMessages()
                    && chatView.getMessageListView().isLastItemVisible()) {
                  showMessageScrollToBottom(false);
                } else {
                  showMessageScrollToBottom(true);
                }
              }
            });
    viewBinding.messageTipsLayout.setOnClickListener(
        new View.OnClickListener() {
          @Override
          public void onClick(View v) {
            if (!chatView.getMessageListView().hasMoreNewerMessages()) {
              chatView.getMessageListView().scrollToEnd();
            } else {
              reloadMessageList();
            }
            lastMessageList.clear();
            showMessageScrollToBottom(false);
          }
        });
    return viewBinding.getRoot();
  }

  @Override
  protected void onReceiveMessage(FetchResult<List<ChatMessageBean>> listFetchResult) {
    if (listFetchResult.getData() == null || listFetchResult.getData().isEmpty()) {
      return;
    }

    // 如果 Handler 中已有待执行的防抖任务，说明用户此前已在底部且消息正在缓冲中，
    // 直接将新消息追加进缓冲区并重置防抖计时，无需再查询 isLastItemVisible() 状态。
    if (hasPendingScrollTask) {
      pendingMessages.addAll(listFetchResult.getData());
      scrollHandler.removeCallbacks(appendAndScrollRunnable);
      scrollHandler.postDelayed(appendAndScrollRunnable, SCROLL_DEBOUNCE_MS);
      return;
    }

    // 窗口模式（列表后仍有未加载消息）：不能直接追加，否则会留下"窗口末尾 .. 新消息"的断层
    if (chatView.getMessageListView().hasMoreNewerMessages()) {
      for (ChatMessageBean message : listFetchResult.getData()) {
        if (!TextUtils.equals(message.getSenderId(), IMKitClient.account())) {
          lastMessageList.add(message);
        }
      }
      if (chatView.getMessageListView().canScrollVertically(-1)
          || chatView.getMessageListView().canScrollVertically(1)) {
        showMessageScrollToBottom(true);
      }
      bufferNewerMessage(listFetchResult.getData());
      return;
    }

    // Handler 中没有任务时，实时判断用户是否在列表底部
    boolean hasMoreNewer = chatView.getMessageListView().hasMoreNewerMessages();
    boolean isAtBottom = !hasMoreNewer && chatView.getMessageListView().isLastItemVisible();

    if (isForeground && isAtBottom) {
      // 在前台且在底部：进入防抖缓冲，合并短时间内多条消息为一次追加+滚动
      hasPendingScrollTask = true;
      pendingMessages.addAll(listFetchResult.getData());
      scrollHandler.removeCallbacks(appendAndScrollRunnable);
      scrollHandler.postDelayed(appendAndScrollRunnable, SCROLL_DEBOUNCE_MS);
    } else {
      // 不在前台，或者用户已滑动到上方，或还有更新消息未加载：追加消息但不滚动，记录未读提示
      for (ChatMessageBean message : listFetchResult.getData()) {
        if (!TextUtils.equals(message.getSenderId(), IMKitClient.account())) {
          lastMessageList.add(message);
        }
      }
      boolean isListScrollable =
          chatView.getMessageListView().canScrollVertically(-1)
              || chatView.getMessageListView().canScrollVertically(1);
      if (isListScrollable) {
        showMessageScrollToBottom(true);
      }
      chatView.appendMessageList(listFetchResult.getData(), false);
    }
  }

  @Override
  protected void onSentMessage(FetchResult<ChatMessageBean> fetchResult) {
    super.onSentMessage(fetchResult);
    if (fetchResult.getType() == FetchResult.FetchType.Add) {
      if (isForeground) {
        showMessageScrollToBottom(false);
        lastMessageList.clear();
      } else {
        showMessageScrollToBottom(true);
      }
    }
  }

  @Override
  public Integer getReplayMessageClickPreviewDialogBgRes() {
    return R.color.color_ededed;
  }

  @Override
  public String getUserInfoRoutePath() {
    return RouterConstant.PATH_FUN_USER_INFO_PAGE;
  }

  protected ChatBaseForwardSelectDialog getForwardSelectDialog() {
    return new FunChatForwardSelectDialog();
  }

  @Override
  protected void onStartForward(String action) {
    super.onStartForward(action);
    ChatUtils.startForwardSelector(
        getContext(), RouterConstant.PATH_FUN_FORWARD_SELECTOR_PAGE, false, forwardLauncher);
  }

  @Override
  public void showForwardConfirmDialog(ArrayList<String> conversationIds) {
    FunChatMessageForwardConfirmDialog confirmDialog =
        FunChatMessageForwardConfirmDialog.createForwardConfirmDialog(
            conversationIds, getConversationName(false), true, forwardAction);
    confirmDialog.setCallback(
        (inputMsg) -> {
          if (!NetworkUtils.isConnected()) {
            Toast.makeText(getContext(), R.string.chat_network_error_tip, Toast.LENGTH_SHORT)
                .show();
            return;
          }
          if (TextUtils.equals(forwardAction, ActionConstants.POP_ACTION_TRANSMIT)) {
            ChatMessageBean msg = getForwardMessage();
            viewModel.sendForwardMessage(msg, inputMsg, conversationIds);
          } else if (TextUtils.equals(
              forwardAction, ActionConstants.POP_ACTION_TRANSLATION_FORWARD)) {
            viewModel.sendTranslationForwardMessage(
                translationForwardText, inputMsg, conversationIds);
            translationForwardText = null;
          } else if (TextUtils.equals(forwardAction, ActionConstants.ACTION_TYPE_MULTI_FORWARD)) {
            viewModel.sendMultiForwardMessage(
                getConversationName(false),
                inputMsg,
                conversationIds,
                ChatMsgCache.getMessageList());
            clearMessageMultiSelectStatus();
          } else if (TextUtils.equals(forwardAction, ActionConstants.ACTION_TYPE_SINGLE_FORWARD)) {
            viewModel.sendForwardMessages(inputMsg, conversationIds, ChatMsgCache.getMessageList());
            clearMessageMultiSelectStatus();
          }
        });
    confirmDialog.show(getParentFragmentManager(), FunChatMessageForwardConfirmDialog.TAG);
  }

  public String getConversationName(boolean useNick) {
    return accountId;
  }

  @Override
  protected void onRevokeMessage(FetchResult<List<MessageRevokeInfo>> fetchResult) {
    super.onRevokeMessage(fetchResult);
    if (fetchResult.getData() == null || fetchResult.getData().isEmpty()) {
      return;
    }
    for (MessageRevokeInfo revokeInfo : fetchResult.getData()) {
      String clientId = revokeInfo.getRevokeMessageClientId();
      for (int index = lastMessageList.size() - 1; index >= 0; index--) {
        ChatMessageBean message = lastMessageList.get(index);
        if (TextUtils.equals(clientId, message.getMsgClientId())) {
          lastMessageList.remove(index);
        }
      }
    }
    refreshMessageTips();
  }

  @Override
  protected void onForegroundReady() {
    if (chatView == null) {
      return;
    }
    chatView.getMessageListView().post(this::refreshMessageTips);
  }

  /** 统一判定"新消息提示"是否展示：有更新的未加载消息、或最后一条不在可视区内时展示 */
  private void refreshMessageTips() {
    if (chatView == null) {
      return;
    }
    boolean show =
        chatView.getMessageListView().hasMoreNewerMessages()
            || !chatView.getMessageListView().isLastItemVisible();
    showMessageScrollToBottom(show);
  }

  @Override
  protected void onLoadMessage(FetchResult<List<ChatMessageBean>> listFetchResult) {
    super.onLoadMessage(listFetchResult);
    chatView.getMessageListView().post(this::refreshMessageTips);
  }

  @Override
  protected void clickMessage(IMMessageInfo messageInfo, int position, boolean isReply) {
    if (messageInfo == null) {
      return;
    }
    if (messageInfo.getMessage().getMessageType() == V2NIMMessageType.V2NIM_MESSAGE_TYPE_CUSTOM) {
      if (messageInfo.getAttachment() instanceof MultiForwardAttachment) {
        XKitRouter.withKey(RouterConstant.PATH_FUN_CHAT_FORWARD_PAGE)
            .withContext(getContext())
            .withParam(RouterConstant.KEY_MESSAGE, messageInfo)
            .navigate();
        return;
      }
    }
    super.clickMessage(messageInfo, position, isReply);
  }

  /**
   * 切换多选状态时，隐藏滚动条
   *
   * @param show
   */
  @Override
  protected void switchMultiSelect(boolean show) {
    super.switchMultiSelect(show);
    if (show) {
      showMessageScrollToBottom(false);
    } else {
      if (!chatView.getMessageListView().isLastItemVisible()) {
        showMessageScrollToBottom(true);
      }
    }
  }

  public void showMessageScrollToBottom(boolean isShow) {
    // 延迟回调可能在页面 detach 后到达，此时读取 getString/getResources 会抛 IllegalStateException
    if (!isAdded() || getContext() == null || viewBinding == null) {
      return;
    }
    if (isShow && !chatView.isMultiSelect()) {
      viewBinding.messageTipsLayout.setVisibility(View.VISIBLE);
      if (lastMessageList.size() > 0) {
        FrameLayout.LayoutParams layoutParams =
            (FrameLayout.LayoutParams) viewBinding.messageTipsLayout.getLayoutParams();
        layoutParams.setMarginEnd(0);
        viewBinding.messageTipsLayout.setLayoutParams(layoutParams);
        viewBinding.messageTipsLayout.setBackgroundResource(R.drawable.fun_bg_shape_left_radius);
        viewBinding.messageTipsTv.setVisibility(View.VISIBLE);
        viewBinding.messageTipsTv.setText(
            String.format(getString(R.string.chat_message_see_bottom), lastMessageList.size()));
      } else {
        viewBinding.messageTipsLayout.setBackgroundResource(R.drawable.fun_bg_shape_circle_radius);
        FrameLayout.LayoutParams layoutParams =
            (FrameLayout.LayoutParams) viewBinding.messageTipsLayout.getLayoutParams();
        layoutParams.setMarginEnd(getResources().getDimensionPixelSize(R.dimen.dimen_16_dp));
        viewBinding.messageTipsLayout.setLayoutParams(layoutParams);

        viewBinding.messageTipsTv.setText("");
        viewBinding.messageTipsTv.setVisibility(View.GONE);
      }
    } else {
      viewBinding.messageTipsLayout.setVisibility(View.GONE);
    }
  }

  @Override
  protected void updateEarliestUnreadEntry(boolean visible, int count) {
    if (viewBinding != null) {
      viewBinding.earliestUnreadTipsLayout.setVisibility(visible ? View.VISIBLE : View.GONE);
      if (visible) {
        viewBinding.earliestUnreadTipsTv.setText(
            String.format(
                getString(R.string.chat_message_earliest_unread_with_num),
                count > 99 ? "99+" : String.valueOf(count)));
      }
    }
  }
}
