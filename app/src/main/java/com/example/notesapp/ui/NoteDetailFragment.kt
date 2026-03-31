package com.example.notesapp.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import coil.load
import com.example.notesapp.R
import com.example.notesapp.data.ChecklistItem
import com.example.notesapp.data.Note
import com.example.notesapp.databinding.FragmentNoteDetailBinding
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NoteDetailFragment : Fragment() {

    private var _binding: FragmentNoteDetailBinding? = null
    private val binding get() = _binding!!
    private val viewModel: NoteViewModel by viewModels()
    private val args: NoteDetailFragmentArgs by navArgs()

    private var currentNote: Note? = null
    private var imageUri: Uri? = null
    private var voiceUri: Uri? = null
    
    private var mediaRecorder: MediaRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var isRecording = false

    private val gson = Gson()
    private var photoFile: File? = null

    private val requestVoicePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            startRecording()
        } else {
            Toast.makeText(requireContext(), "Voice recording permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    private val requestCameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            takePhoto()
        } else {
            Toast.makeText(requireContext(), "Camera permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            imageUri = result.data?.data
            binding.imageViewDetail.visibility = View.VISIBLE
            binding.imageViewDetail.load(imageUri)
        }
    }

    private val takePhotoLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            imageUri = Uri.fromFile(photoFile)
            binding.imageViewDetail.visibility = View.VISIBLE
            binding.imageViewDetail.load(imageUri)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentNoteDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val noteId = args.noteId
        if (noteId != -1) {
            lifecycleScope.launch {
                currentNote = viewModel.getNoteById(noteId)
                currentNote?.let { note ->
                    binding.editTextTitle.setText(note.title)
                    binding.editTextContent.setText(note.content)
                    note.imageUri?.let {
                        imageUri = Uri.parse(it)
                        binding.imageViewDetail.visibility = View.VISIBLE
                        binding.imageViewDetail.load(imageUri)
                    }
                    note.voiceUri?.let {
                        voiceUri = Uri.parse(it)
                        binding.voicePlayerContainer.visibility = View.VISIBLE
                    }
                    note.checklistJson?.let { json ->
                        if (json.isNotEmpty()) {
                            val type = object : TypeToken<List<ChecklistItem>>() {}.type
                            val items: List<ChecklistItem> = gson.fromJson(json, type)
                            items.forEach { item -> addChecklistItemToView(item) }
                            binding.btnAddChecklistItem.visibility = View.VISIBLE
                        }
                    }
                }
            }
        }

        binding.btnAttachImage.setOnClickListener {
            val options = arrayOf("Gallery", "Camera")
            androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle("Select Image")
                .setItems(options) { _, which ->
                    if (which == 0) {
                        val intent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
                        pickImageLauncher.launch(intent)
                    } else {
                        checkCameraPermissionAndTakePhoto()
                    }
                }.show()
        }

        binding.btnRecordVoice.setOnClickListener {
            if (isRecording) {
                stopRecording()
            } else {
                checkVoicePermission()
            }
        }

        binding.btnPlayVoice.setOnClickListener {
            playVoice()
        }

        binding.btnToggleChecklist.setOnClickListener {
            binding.btnAddChecklistItem.visibility = View.VISIBLE
            addChecklistItemToView(ChecklistItem("", false))
        }

        binding.btnAddChecklistItem.setOnClickListener {
            addChecklistItemToView(ChecklistItem("", false))
        }

        binding.btnDeleteNote.setOnClickListener {
            currentNote?.let {
                viewModel.delete(it)
                findNavController().navigateUp()
            } ?: findNavController().navigateUp()
        }
    }

    private fun checkCameraPermissionAndTakePhoto() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        } else {
            takePhoto()
        }
    }

    private fun takePhoto() {
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        photoFile = createImageFile()
        photoFile?.let {
            val photoURI = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", it)
            intent.putExtra(MediaStore.EXTRA_OUTPUT, photoURI)
            takePhotoLauncher.launch(intent)
        }
    }

    private fun createImageFile(): File? {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val storageDir = requireContext().getExternalFilesDir(Environment.DIRECTORY_PICTURES)
        return try {
            File.createTempFile("JPEG_${timeStamp}_", ".jpg", storageDir)
        } catch (ex: IOException) {
            null
        }
    }

    private fun addChecklistItemToView(item: ChecklistItem) {
        val itemView = LayoutInflater.from(requireContext()).inflate(R.layout.item_checklist, binding.checklistContainer, false)
        val checkBox = itemView.findViewById<CheckBox>(R.id.checkBox)
        val editText = itemView.findViewById<EditText>(R.id.editTextItem)
        val btnDelete = itemView.findViewById<ImageButton>(R.id.btnDeleteItem)

        checkBox.isChecked = item.isChecked
        editText.setText(item.text)

        btnDelete.setOnClickListener {
            binding.checklistContainer.removeView(itemView)
        }

        binding.checklistContainer.addView(itemView)
    }

    private fun checkVoicePermission() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestVoicePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            startRecording()
        }
    }

    private fun startRecording() {
        val fileName = "${requireContext().externalCacheDir?.absolutePath}/voice_record_${System.currentTimeMillis()}.3gp"
        voiceUri = Uri.fromFile(File(fileName))
        
        mediaRecorder = MediaRecorder().apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.THREE_GPP)
            setOutputFile(fileName)
            setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB)
            try {
                prepare()
                start()
                isRecording = true
                binding.btnRecordVoice.setImageResource(android.R.drawable.ic_media_pause)
                Toast.makeText(requireContext(), "Recording...", Toast.LENGTH_SHORT).show()
            } catch (e: IOException) {
                e.printStackTrace()
            }
        }
    }

    private fun stopRecording() {
        mediaRecorder?.apply {
            try {
                stop()
            } catch (e: RuntimeException) {
                // stop() can fail if no audio was recorded
            }
            release()
        }
        mediaRecorder = null
        isRecording = false
        binding.btnRecordVoice.setImageResource(android.R.drawable.ic_btn_speak_now)
        binding.voicePlayerContainer.visibility = View.VISIBLE
        Toast.makeText(requireContext(), "Recording saved", Toast.LENGTH_SHORT).show()
    }

    private fun playVoice() {
        voiceUri?.let {
            mediaPlayer = MediaPlayer().apply {
                try {
                    setDataSource(requireContext(), it)
                    prepare()
                    start()
                } catch (e: IOException) {
                    e.printStackTrace()
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        saveNote()
    }

    private fun saveNote() {
        val title = binding.editTextTitle.text.toString()
        val content = binding.editTextContent.text.toString()

        val checklistItems = mutableListOf<ChecklistItem>()
        for (i in 0 until binding.checklistContainer.childCount) {
            val view = binding.checklistContainer.getChildAt(i)
            val checkBox = view.findViewById<CheckBox>(R.id.checkBox)
            val editText = view.findViewById<EditText>(R.id.editTextItem)
            checklistItems.add(ChecklistItem(editText.text.toString(), checkBox.isChecked))
        }
        val checklistJson = if (checklistItems.isNotEmpty()) gson.toJson(checklistItems) else null

        if (title.isEmpty() && content.isEmpty() && imageUri == null && voiceUri == null && (checklistJson == null || checklistJson == "[]")) return

        val note = Note(
            id = currentNote?.id ?: 0,
            title = title,
            content = content,
            imageUri = imageUri?.toString(),
            voiceUri = voiceUri?.toString(),
            checklistJson = checklistJson
        )

        if (currentNote == null) {
            viewModel.insert(note)
        } else {
            viewModel.update(note)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        mediaRecorder?.release()
        mediaPlayer?.release()
        _binding = null
    }
}
