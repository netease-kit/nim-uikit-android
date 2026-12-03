// Copyright (c) 2022 NetEase, Inc. All rights reserved.
// Use of this source code is governed by a MIT license that can be
// found in the LICENSE file.

package com.netease.yunxin.kit.chatkit.ui.fun.view.message.viewholder;

import android.text.TextUtils;
import android.text.style.ImageSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import com.netease.nimlib.sdk.v2.message.V2NIMMessageRefer;
import com.netease.nimlib.sdk.v2.message.enums.V2NIMMessageAIStreamStatus;
import com.netease.nimlib.sdk.v2.message.enums.V2NIMMessageType;
import com.netease.yunxin.kit.chatkit.IMKitConfigCenter;
import com.netease.yunxin.kit.chatkit.manager.UserAIBotManager;
import com.netease.yunxin.kit.chatkit.ui.R;
import com.netease.yunxin.kit.chatkit.ui.common.MessageHelper;
import com.netease.yunxin.kit.chatkit.ui.common.TextLinkifyUtils;
import com.netease.yunxin.kit.chatkit.ui.databinding.ChatBaseMessageViewHolderBinding;
import com.netease.yunxin.kit.chatkit.ui.databinding.FunChatMessageTextViewHolderBinding;
import com.netease.yunxin.kit.chatkit.ui.model.ChatMessageBean;
import com.netease.yunxin.kit.chatkit.ui.textSelectionHelper.SelectableTextHelper;
import com.netease.yunxin.kit.chatkit.ui.view.MarkDownViwUtils;
import com.netease.yunxin.kit.common.utils.SizeUtils;
import com.netease.yunxin.kit.corekit.im2.IMKitClient;

/** view holder for Text message */
public class ChatTextMessageViewHolder extends FunChatBaseMessageViewHolder {

  FunChatMessageTextViewHolderBinding textBinding;

  public ChatTextMessageViewHolder(@NonNull ChatBaseMessageViewHolderBinding parent, int viewType) {
    super(parent, viewType);
  }

  @Override
  public void addViewToMessageContainer() {
    textBinding =
        FunChatMessageTextViewHolderBinding.inflate(
            LayoutInflater.from(parent.getContext()), getMessageContentContainer(), true);
  }

  @Override
  protected void onMessageBackgroundConfig(ChatMessageBean messageBean) {
    super.onMessageBackgroundConfig(messageBean);
    // 消息体和译文使用 messageContentGroup 的整体背景，避免子 View 背景重叠。
    if (textBinding != null) {
      textBinding.flMessageBody.setBackground(null);
      textBinding.llTranslation.setBackground(null);
    }
  }

  @Override
  public void bindData(ChatMessageBean message, ChatMessageBean lastMessage) {
    super.bindData(message, lastMessage);
    baseViewBinding.messageUpdateRefresh.setImageResource(R.drawable.fun_ic_chat_ai_refresh);
    baseViewBinding.messageUpdateStop.setImageResource(R.drawable.fun_ic_chat_ai_stop);
    setMessageText(message);
    syncRootGravity();
    bindTranslation(message);
    initEvent();
  }

  @Override
  protected void onLayoutConfig(ChatMessageBean messageBean) {
    super.onLayoutConfig(messageBean);
    ViewGroup.MarginLayoutParams rootParams =
        (ViewGroup.MarginLayoutParams) textBinding.getRoot().getLayoutParams();
    // 尾巴侧（自己发在右、收到的在左）多留 2dp，另一侧再收 2dp，与富文本保持一致
    int baseMargin = parent.getResources().getDimensionPixelSize(R.dimen.dimen_14_dp);
    int insetMargin = parent.getResources().getDimensionPixelSize(R.dimen.dimen_2_dp);
    boolean receivedStyle = showReceiveUIStyle();
    rootParams.setMarginStart(receivedStyle ? baseMargin : baseMargin - insetMargin);
    rootParams.setMarginEnd(receivedStyle ? baseMargin - insetMargin : baseMargin);
    textBinding.getRoot().setLayoutParams(rootParams);

    int contentInset = parent.getResources().getDimensionPixelSize(R.dimen.dimen_2_dp);
    textBinding.messageText.setPaddingRelative(
        showReceiveUIStyle() ? contentInset : 0,
        textBinding.messageText.getPaddingTop(),
        showReceiveUIStyle() ? 0 : contentInset,
        textBinding.messageText.getPaddingBottom());
  }

  @Override
  protected void onMessageUpdate(ChatMessageBean data) {
    super.onMessageUpdate(data);
    setMessageText(data);
    bindTranslation(data);
  }

  @Override
  protected boolean needShowMultiSelect() {
    return super.needShowMultiSelect() && !this.currentMessage.AIMessageStreaming();
  }

  @Override
  protected void setSelectStatus(ChatMessageBean message) {
    super.setSelectStatus(message);
    updateOperateView();
  }

  @Override
  protected void onTranslationUpdate(ChatMessageBean message) {
    bindTranslation(message);
  }

  /** 同步根容器的 gravity，保证发送方消息的原文气泡和译文气泡都右对齐， 避免译文出现时内容宽度撑大后与右侧头像间距异常。 */
  private void syncRootGravity() {
    if (textBinding == null) return;
    android.widget.LinearLayout root = (android.widget.LinearLayout) textBinding.getRoot();
    if (showReceiveUIStyle()) {
      root.setGravity(android.view.Gravity.START);
    } else {
      root.setGravity(android.view.Gravity.START);
    }
  }

  /** 绑定译文展示区域（Fun 皮肤：独立译文气泡） */
  private void bindTranslation(ChatMessageBean message) {
    com.netease.yunxin.kit.chatkit.model.TranslationInfo info = message.getTranslationInfo();
    boolean hasTranslation =
        isChatMsg()
            && info != null
            && !android.text.TextUtils.isEmpty(info.getTranslatedText())
            && message.isTranslationVisible();
    if (hasTranslation) {
      textBinding.llTranslation.setVisibility(View.VISIBLE);
      textBinding.translationText.setText(info.getTranslatedText());
      // 翻译内容左侧与消息主体对齐；发送方保留右侧边界间距。
      android.view.ViewGroup.MarginLayoutParams lp =
          (android.view.ViewGroup.MarginLayoutParams) textBinding.llTranslation.getLayoutParams();
      int margin = SizeUtils.dp2px(5);
      int contentInset = parent.getResources().getDimensionPixelSize(R.dimen.dimen_4_dp);
      lp.setMarginStart(showReceiveUIStyle() ? contentInset : 0);
      lp.setMarginEnd(showReceiveUIStyle() ? 0 : margin);
      textBinding.llTranslation.setLayoutParams(lp);
      // 译文气泡长按：弹出复制/转发/隐藏菜单
      textBinding.llTranslation.setOnLongClickListener(
          v -> {
            if (itemClickListener != null) {
              itemClickListener.onTranslationLongClick(v, position, message);
            }
            return true;
          });
    } else {
      textBinding.llTranslation.setVisibility(View.GONE);
      textBinding.llTranslation.setOnLongClickListener(null);
    }
  }

  private void setMessageText(ChatMessageBean message) {
    // 设置消息文本
    if (showReceiveUIStyle()) {
      if (properties.getReceiveMessageTextSize() != null) {
        textBinding.messageText.setTextSize(properties.getReceiveMessageTextSize());
      }
      if (properties.getReceiveMessageTextColor() != null) {
        textBinding.messageText.setTextColor(properties.getReceiveMessageTextColor());
      }
    } else {
      if (properties.getSelfMessageTextSize() != null) {
        textBinding.messageText.setTextSize(properties.getSelfMessageTextSize());
      }
      if (properties.getSelfMessageTextColor() != null) {
        textBinding.messageText.setTextColor(properties.getSelfMessageTextColor());
      }
    }

    if (message.getMessageData().getMessage().getMessageType()
        == V2NIMMessageType.V2NIM_MESSAGE_TYPE_TEXT) {
      String text = message.getMessageData().getText();
      if (message.isAIResponseMsg()) {
        updateOperateView();
        V2NIMMessageAIStreamStatus aiStreamStatus = message.getAIConfig().getAIStreamStatus();
        if (aiStreamStatus
            != V2NIMMessageAIStreamStatus.V2NIM_MESSAGE_AI_STREAM_STATUS_PLACEHOLDER) {
          if (!TextUtils.isEmpty(currentMessage.getKeyword())) {
            MessageHelper.identifyFaceExpressionAndHighlight(
                textBinding.getRoot().getContext(),
                textBinding.messageText,
                message.getMessageData().getText(),
                currentMessage.getKeyword(),
                textBinding
                    .getRoot()
                    .getContext()
                    .getResources()
                    .getColor(R.color.fun_chat_message_highlight_color));
          } else if (TextUtils.isEmpty(text)
              && aiStreamStatus
                  == V2NIMMessageAIStreamStatus.V2NIM_MESSAGE_AI_STREAM_STATUS_ABORTED) {
            text = textBinding.getRoot().getContext().getString(R.string.chat_ai_error);
            textBinding.messageText.setText(text);
          } else {
            MarkDownViwUtils.makeMarkDown(
                textBinding.getRoot().getContext(), textBinding.messageText, text);
          }
        }
        if (aiStreamStatus != V2NIMMessageAIStreamStatus.V2NIM_MESSAGE_AI_STREAM_STATUS_PLACEHOLDER
            && aiStreamStatus
                != V2NIMMessageAIStreamStatus.V2NIM_MESSAGE_AI_STREAM_STATUS_STREAMING) {
          setSelectStatus(message);
        }
      } else if (UserAIBotManager.isUserAIBot(message.getSenderId())) {
        MarkDownViwUtils.makeMarkDown(
            textBinding.getRoot().getContext(), textBinding.messageText, text);
      } else {
        if (!TextUtils.isEmpty(currentMessage.getKeyword())) {
          MessageHelper.identifyFaceExpressionAndHighlight(
              textBinding.getRoot().getContext(),
              textBinding.messageText,
              message.getMessageData().getText(),
              currentMessage.getKeyword(),
              textBinding
                  .getRoot()
                  .getContext()
                  .getResources()
                  .getColor(R.color.fun_chat_message_highlight_color));
        } else if (!isChatMsg() || !IMKitConfigCenter.getEnableAtMessage()) {
          MessageHelper.identifyFaceExpression(
              textBinding.getRoot().getContext(),
              textBinding.messageText,
              message.getMessageData().getText(),
              ImageSpan.ALIGN_BOTTOM);
        } else {
          MessageHelper.identifyExpression(
              textBinding.getRoot().getContext(),
              textBinding.messageText,
              message.getMessageData().getMessage());
        }
      }
    } else {
      //暂不支持消息展示提示信息
      textBinding.messageText.setText(
          parent.getContext().getResources().getString(R.string.chat_message_not_support_tips));
    }
    if (TextUtils.isEmpty(currentMessage.keyword)) {
      TextLinkifyUtils.addLinks(
          textBinding.messageText, itemClickListener, position, currentMessage, properties);
    }
  }

  private void updateOperateView() {
    if (currentMessage.isAIResponseMsg() && isChatMsg()) {
      V2NIMMessageAIStreamStatus aiStreamStatus = currentMessage.getAIConfig().getAIStreamStatus();
      V2NIMMessageRefer threadInfo = currentMessage.getReplyMessageRefer();
      if (aiStreamStatus == V2NIMMessageAIStreamStatus.V2NIM_MESSAGE_AI_STREAM_STATUS_PLACEHOLDER) {
        if (TextUtils.equals(threadInfo.getSenderId(), IMKitClient.account()) && !isMultiSelect) {
          baseViewBinding.messageUpdateRefresh.setVisibility(View.GONE);
          baseViewBinding.messageUpdateStop.setVisibility(View.VISIBLE);
          baseViewBinding.messageUpdateOperate.setVisibility(View.VISIBLE);
        } else {
          baseViewBinding.messageUpdateRefresh.setVisibility(View.GONE);
          baseViewBinding.messageUpdateStop.setVisibility(View.GONE);
          baseViewBinding.messageUpdateOperate.setVisibility(View.GONE);
        }
        textBinding.messageLoading.setVisibility(View.VISIBLE);
        textBinding.messageText.setVisibility(View.VISIBLE);
      } else {
        if (TextUtils.equals(threadInfo.getSenderId(), IMKitClient.account()) && !isMultiSelect) {
          if (aiStreamStatus
              == V2NIMMessageAIStreamStatus.V2NIM_MESSAGE_AI_STREAM_STATUS_STREAMING) {
            baseViewBinding.messageUpdateRefresh.setVisibility(View.GONE);
            baseViewBinding.messageUpdateStop.setVisibility(View.VISIBLE);
          } else {
            baseViewBinding.messageUpdateRefresh.setVisibility(View.VISIBLE);
            baseViewBinding.messageUpdateStop.setVisibility(View.GONE);
          }
          baseViewBinding.messageUpdateOperate.setVisibility(View.VISIBLE);
        } else {
          baseViewBinding.messageUpdateRefresh.setVisibility(View.GONE);
          baseViewBinding.messageUpdateStop.setVisibility(View.GONE);
          baseViewBinding.messageUpdateOperate.setVisibility(View.GONE);
        }
        textBinding.messageLoading.setVisibility(View.GONE);
        textBinding.messageText.setVisibility(View.VISIBLE);
      }
    } else {
      baseViewBinding.messageUpdateRefresh.setVisibility(View.GONE);
      baseViewBinding.messageUpdateStop.setVisibility(View.GONE);
      baseViewBinding.messageUpdateOperate.setVisibility(View.GONE);
      textBinding.messageLoading.setVisibility(View.GONE);
      textBinding.messageText.setVisibility(View.VISIBLE);
    }
  }

  private void initEvent() {
    //    设置选中文本监听回调
    SelectableTextHelper.getInstance()
        .setSelectableOnChangeListener(
            (view, pos, msg, text, isSelectAll) -> {
              if (itemClickListener != null) {
                itemClickListener.onTextSelected(view, pos, msg, text.toString(), isSelectAll);
              }
            });
    //    设置长按事件
    if (!isMultiSelect) {
      textBinding.messageText.setOnLongClickListener(
          v -> {
            if (isMultiSelect) {
              return true;
            }
            SelectableTextHelper.getInstance()
                .showSelectView(
                    textBinding.messageText,
                    textBinding.messageText.getLayout(),
                    position,
                    currentMessage);
            return true;
          });
    } else {
      textBinding.messageText.setOnLongClickListener(null);
    }

    //    设置点击事件
    if (!isMultiSelect) {
      if (itemClickListener != null) {
        textBinding.messageText.setOnClickListener(
            v -> {
              SelectableTextHelper.getInstance().dismiss();
              itemClickListener.onMessageClick(textBinding.messageText, position, currentMessage);
            });
      }
    } else {
      textBinding.messageText.setOnClickListener(this::clickSelect);
    }

    baseViewBinding.messageUpdateStop.setOnClickListener(
        v -> {
          itemClickListener.onAIMessageStreamStop(v, position, currentMessage.getMessageData());
        });
    baseViewBinding.messageUpdateRefresh.setOnClickListener(
        v -> {
          itemClickListener.onAIMessageRefresh(v, position, currentMessage.getMessageData());
        });
  }

  @Override
  public void onMessageRevokeStatus(ChatMessageBean data) {
    super.onMessageRevokeStatus(data);
    if (revokedViewBinding != null) {
      if (!MessageHelper.revokeMsgIsEdit(data)) {
        revokedViewBinding.tvAction.setVisibility(View.GONE);
      }
    }
  }
}
