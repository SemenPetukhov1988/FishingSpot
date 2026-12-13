package ru.semen.fishingspot.admin

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import ru.semen.fishingspot.databinding.FragmentAdminModerationBinding
import ru.semen.fishingspot.map.point.data.FishingSpot

class AdminModerationFragment : Fragment() {

    private var _binding: FragmentAdminModerationBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AdminModerationViewModel by viewModels()
    private lateinit var adapter: AdminModerationAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAdminModerationBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupRecyclerView()
        observeData()

        binding.btnBack.setOnClickListener {
            findNavController().popBackStack()
        }

        binding.swipeRefresh.setOnRefreshListener {
            viewModel.loadPendingSpots()
        }
    }

    private fun setupRecyclerView() {
        adapter = AdminModerationAdapter(
            onApproveClick = { spotId ->
                viewModel.approveSpot(spotId)
            },
            onRejectClick = { spot ->
                showRejectDialog(spot)
            },
            onShowMapClick = { spot ->
                AdminDualMapDialog.newInstance(
                    spotLat = spot.latitude,
                    spotLon = spot.longitude,
                    authorLat = spot.authorLat,
                    authorLon = spot.authorLon
                ).show(childFragmentManager, "admin_dual_map")
            }
        )

        binding.rvPendingSpots.layoutManager = LinearLayoutManager(requireContext())
        binding.rvPendingSpots.adapter = adapter
    }

    // ✅ ОБНОВЛЕННЫЙ ДИАЛОГ ОТКЛОНЕНИЯ
    private fun showRejectDialog(spot: FishingSpot) {
        // Создаем и показываем шторку
        val bottomSheet = RejectReasonBottomSheet { reason ->
            // Этот код выполнится, когда пользователь нажмет "Отклонить" в шторке
            // Пока просто удаляем точку. Позже добавим отправку reason.
            viewModel.rejectSpot(spot.documentId)
            Toast.makeText(requireContext(), "Отклонено: $reason", Toast.LENGTH_SHORT).show()
        }
        bottomSheet.show(childFragmentManager, "RejectReasonBottomSheet")
    }

    private fun observeData() {
        viewModel.pendingSpots.observe(viewLifecycleOwner) { spots ->
            adapter.submitList(spots)
            binding.tvEmpty.visibility = if (spots.isEmpty()) View.VISIBLE else View.GONE
            binding.rvPendingSpots.visibility = if (spots.isEmpty()) View.GONE else View.VISIBLE
        }

        viewModel.isLoading.observe(viewLifecycleOwner) { isLoading ->
            binding.swipeRefresh.isRefreshing = isLoading
        }

        viewModel.message.observe(viewLifecycleOwner) { msg ->
            if (!msg.isNullOrEmpty()) {
                Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                viewModel.clearMessage()
            }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}