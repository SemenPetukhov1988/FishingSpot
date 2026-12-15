package ru.semen.fishingspot.messages

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.DialogFragment
import androidx.navigation.fragment.findNavController
import ru.semen.fishingspot.R
import ru.semen.fishingspot.databinding.DialogNoInternetBinding
import ru.semen.fishingspot.utils.LocationHelper
import ru.semen.fishingspot.utils.NetworkMonitor

class NoInternetDialogFragment : DialogFragment() {

    private var _binding: DialogNoInternetBinding? = null
    private val binding get() = _binding!!

    private lateinit var networkMonitor: NetworkMonitor

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            fetchLocationAndOpenAddPoint()
        } else {
            Toast.makeText(requireContext(), "Без разрешения на геолокацию черновик создать нельзя", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isCancelable = false
        setStyle(STYLE_NORMAL, android.R.style.Theme_Material_Light_Dialog_NoActionBar)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogNoInternetBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        // ✅ Фиксируем ширину окна диалога — 90% экрана
        dialog?.window?.apply {
            val width = (resources.displayMetrics.widthPixels * 0.9).toInt()
            setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
            setBackgroundDrawableResource(android.R.color.transparent)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        networkMonitor = NetworkMonitor.getInstance(requireContext())

        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    requireActivity().finish()
                }
            }
        )

        binding.btnCreateDraft.setOnClickListener {
            checkPermissionAndFetch()
        }

        binding.btnRetry.setOnClickListener {
            if (networkMonitor.value == true) {
                Toast.makeText(requireContext(), "Интернет появился!", Toast.LENGTH_SHORT).show()
                dismiss()
            } else {
                Toast.makeText(requireContext(), "Интернет всё ещё отсутствует", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnClose.setOnClickListener {
            requireActivity().finish()
        }
    }

    private fun checkPermissionAndFetch() {
        val hasFine = ContextCompat.checkSelfPermission(
            requireContext(), Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (hasFine || hasCoarse) {
            fetchLocationAndOpenAddPoint()
        } else {
            requestPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private fun fetchLocationAndOpenAddPoint() {
        if (_binding == null) return
        binding.btnCreateDraft.isEnabled = false
        binding.btnCreateDraft.text = "Определяем местоположение..."

        LocationHelper.getCurrentLocation(
            context = requireContext(),
            onSuccess = { lat, lon ->
                if (_binding == null) return@getCurrentLocation
                binding.btnCreateDraft.isEnabled = true
                binding.btnCreateDraft.text = "Создать черновик точки"

                val bundle = Bundle().apply {
                    putDouble("LAT", lat)
                    putDouble("LON", lon)
                }
                dismiss()
                findNavController().navigate(R.id.action_mainTabs_to_addPoint, bundle)
            },
            onError = { message ->
                if (_binding == null) return@getCurrentLocation
                binding.btnCreateDraft.isEnabled = true
                binding.btnCreateDraft.text = "Создать черновик точки"
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
            }
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}