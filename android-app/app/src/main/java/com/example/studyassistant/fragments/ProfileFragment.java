package com.example.studyassistant.fragments;

import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.example.studyassistant.R;
import com.example.studyassistant.interfaces.NavigationHost;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.network.dto.AuthDtos;
import com.example.studyassistant.repositories.AuthRepository;
import com.example.studyassistant.utils.SessionManager;

/**
 * Fragment Hồ sơ cá nhân (Màn hình 19 - Module 1).
 * Hỗ trợ xem thông tin tài khoản, cập nhật họ tên, thay đổi mật khẩu, mở Cài đặt và Đăng xuất.
 */
public class ProfileFragment extends Fragment {

    private NavigationHost navigationHost;
    private TextView tvProfileFullName;
    private TextView tvProfileEmail;
    private TextView tvProfileAuthMode;
    private TextView tvProfileBackendUrl;

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        if (context instanceof NavigationHost) {
            navigationHost = (NavigationHost) context;
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_profile, container, false);
        tvProfileFullName = view.findViewById(R.id.tvProfileFullName);
        tvProfileEmail = view.findViewById(R.id.tvProfileEmail);
        tvProfileAuthMode = view.findViewById(R.id.tvProfileAuthMode);
        tvProfileBackendUrl = view.findViewById(R.id.tvProfileBackendUrl);

        Button btnProfileEditName = view.findViewById(R.id.btnProfileEditName);
        Button btnProfileChangePassword = view.findViewById(R.id.btnProfileChangePassword);
        Button btnProfileOpenSettings = view.findViewById(R.id.btnProfileOpenSettings);
        Button btnProfileLogout = view.findViewById(R.id.btnProfileLogout);

        btnProfileEditName.setOnClickListener(v -> showEditProfileDialog());
        btnProfileChangePassword.setOnClickListener(v -> showChangePasswordDialog());

        btnProfileOpenSettings.setOnClickListener(v -> {
            if (navigationHost != null) {
                navigationHost.openSettingsScreen();
            }
        });

        btnProfileLogout.setOnClickListener(v -> {
            if (navigationHost != null) {
                navigationHost.performLogout();
            }
        });

        refreshProfileView();
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshProfileView();
    }

    @Override
    public void onDetach() {
        navigationHost = null;
        super.onDetach();
    }

    private void refreshProfileView() {
        Context context = getContext();
        if (context == null) {
            return;
        }
        SessionManager sessionManager = new SessionManager(context);
        tvProfileFullName.setText(sessionManager.getUserFullName());
        tvProfileEmail.setText(sessionManager.getUserEmail());
        tvProfileAuthMode.setText(sessionManager.isRemoteSession()
                ? "Chế độ: Đã xác thực máy chủ (Online)"
                : "Chế độ: Phiên cục bộ (Offline)");
        tvProfileBackendUrl.setText("Backend URL: " + sessionManager.getBackendUrl());
    }

    private void showEditProfileDialog() {
        Context context = getContext();
        if (context == null) return;
        SessionManager sm = new SessionManager(context);

        EditText input = new EditText(context);
        input.setHint("Họ và tên hiển thị");
        input.setText(sm.getUserFullName());
        input.setSelection(input.getText().length());
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(context)
                .setTitle("Cập nhật thông tin cá nhân")
                .setView(input)
                .setPositiveButton("Lưu", (dialog, which) -> {
                    String newName = input.getText().toString().trim();
                    if (newName.length() < 2) {
                        Toast.makeText(context,
                                "Họ tên cần ít nhất 2 ký tự", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!sm.isRemoteSession()) {
                        sm.saveLocalOfflineSession(
                                newName, sm.getUserEmail(), sm.shouldAutoLoginOnLaunch());
                        refreshProfileView();
                        Toast.makeText(context, "Đã cập nhật hồ sơ cục bộ", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    new AuthRepository(context).updateProfile(newName,
                            new ApiCallback<AuthDtos.UserDto>() {
                                @Override
                                public void onSuccess(AuthDtos.UserDto result) {
                                    if (!isAdded()) return;
                                    refreshProfileView();
                                    Toast.makeText(requireContext(),
                                            "Đã đồng bộ hồ sơ lên máy chủ", Toast.LENGTH_SHORT).show();
                                }

                                @Override
                                public void onError(int statusCode, String message) {
                                    if (!isAdded()) return;
                                    Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
                                }
                            });
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void showChangePasswordDialog() {
        Context context = getContext();
        if (context == null) return;
        SessionManager sm = new SessionManager(context);

        if (!sm.isRemoteSession()) {
            new AlertDialog.Builder(context)
                    .setTitle("Chế độ Cục bộ")
                    .setMessage("Bạn đang ở phiên cục bộ không mật khẩu. Vui lòng đăng nhập tài khoản trực tuyến để đổi mật khẩu trên máy chủ.")
                    .setPositiveButton("Đóng", null)
                    .show();
            return;
        }

        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad / 2, pad, 0);

        EditText edtCurrent = new EditText(context);
        edtCurrent.setHint("Mật khẩu hiện tại");
        edtCurrent.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        container.addView(edtCurrent);

        EditText edtNew = new EditText(context);
        edtNew.setHint("Mật khẩu mới (>= 6 ký tự)");
        edtNew.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        container.addView(edtNew);

        EditText edtConfirm = new EditText(context);
        edtConfirm.setHint("Nhập lại mật khẩu mới");
        edtConfirm.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        container.addView(edtConfirm);

        new AlertDialog.Builder(context)
                .setTitle("Thay đổi mật khẩu")
                .setView(container)
                .setPositiveButton("Xác nhận", (dialog, which) -> {
                    String cur = edtCurrent.getText().toString();
                    String nw = edtNew.getText().toString();
                    String cf = edtConfirm.getText().toString();
                    if (nw.length() < 6) {
                        Toast.makeText(context,
                                "Mật khẩu mới phải từ 6 ký tự trở lên", Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (!nw.equals(cf)) {
                        Toast.makeText(context,
                                "Mật khẩu xác nhận không khớp", Toast.LENGTH_LONG).show();
                        return;
                    }
                    new AuthRepository(context).changePassword(cur, nw, new ApiCallback<Boolean>() {
                        @Override
                        public void onSuccess(Boolean result) {
                            if (!isAdded()) return;
                            Toast.makeText(requireContext(),
                                    "Đổi mật khẩu thành công!", Toast.LENGTH_SHORT).show();
                        }

                        @Override
                        public void onError(int statusCode, String message) {
                            if (!isAdded()) return;
                            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton("Hủy", null)
                .show();
    }
}
