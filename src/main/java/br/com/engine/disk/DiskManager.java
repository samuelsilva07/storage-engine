package br.com.engine.disk;
import br.com.engine.record.Record;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.zip.CRC32C;
import java.nio.ByteBuffer;

import br.com.engine.record.RecordStatus;

public class DiskManager implements IDiskManager {
	//CONSTANTES
	static final int COMPACTION_SIZE_THRESHOLD = 1024 * 1024 * 4;
	static final int MAX_TOMBSTONE_PERCENT = 25;
	static final byte[] SYNC_MARKER = { 0x52, 0x45, 0x43, 0x44 }; //RECD em ascii
	static final int MAX_VALUE_SIZE = 64 * 1024 * 1024;
	static final String STORAGE_FILE_NAME = "engineRecords.dat";
	static final String TEMP_FILE_NAME = "dataTemp.dat";
	static final int ACTIVE_STATUS = RecordStatus.ACTIVE.getStatus();
	static final int INACTIVE_STATUS = RecordStatus.NOACTIVE.getStatus();

	static final int SYNC_MARKER_SIZE = Integer.BYTES;
	static final int STATUS_SIZE = Byte.BYTES;
	static final int KEY_SIZE = Long.BYTES;
	static final int LENGTH_SIZE = Integer.BYTES;
	static final int CHECKSUM_SIZE = Integer.BYTES;

	static final int STATUS_OFFSET = SYNC_MARKER_SIZE;

	static final int HEADER_SIZE =
			SYNC_MARKER_SIZE
					+ STATUS_SIZE
					+ KEY_SIZE
					+ LENGTH_SIZE
					+ CHECKSUM_SIZE;

	//DECLARAÇÃO DE INSTÂNCIAS
	private final File file;
	private RandomAccessFile raf;
	private boolean mapUpToDate = false;
	private long activeBytes = 0, inactiveBytes = 0;

	//ESTRUTURAS
	private record Header(long address, int status, long key, int valueSize, long checksum) {
		int totalSize()   { return HEADER_SIZE + valueSize; }
		long nextAddress() { return address + totalSize(); }
		boolean isActive() { return status == ACTIVE_STATUS; }
	}

	@FunctionalInterface
	private interface RecordVisitor {
		void visit(Header header) throws IOException;
	}

	//CONSTRUTOR
	public DiskManager(String folderPath) throws IOException {
		file = new File(folderPath, STORAGE_FILE_NAME);
		constructorHelper(false);
	}

	public DiskManager(String folderPath, boolean truncate) throws IOException {
		file = new File(folderPath, STORAGE_FILE_NAME);
		constructorHelper(truncate);
	}

	private void constructorHelper(boolean truncate) throws IOException {
		Files.createDirectories(file.toPath().getParent());
		raf = new RandomAccessFile(file, "rw");
		try {
			long end = scan(h -> {
				if (h.isActive()) activeBytes += h.totalSize();
				else inactiveBytes += h.totalSize();
			});
			long tail = tailBytes(end);
			if (tail  != 0) {
				if(truncate){
					raf.setLength(end);
					raf.getFD().sync();
					System.out.println("Cauda corrompida removida: " + tail +
							" bytes a partir do byte " + end);
				}
				else{
					throw corruptedTail(end, tail);
				}
			}
			makeAndValidateAddressMap();
		} catch (IOException | RuntimeException e) {
			raf.close();
			throw e;
		}
	}

	//MÉTODOS DA INTERFACE

	@Override
	public Long put(Record record, Long address) throws IOException {
		byte[] bytes = record.value().getBytes(StandardCharsets.UTF_8);
		if (bytes.length > MAX_VALUE_SIZE) {
			throw new IllegalArgumentException("Valor excede " + MAX_VALUE_SIZE + " bytes");
		}
		raf.seek(raf.length());
		long newAddress = raf.getFilePointer();
		Header header = new Header(newAddress, ACTIVE_STATUS,
				record.key(), bytes.length, getChecksum(record.key(), bytes));
		writeRecord(raf, header, bytes);
		raf.getFD().sync();
		markAsInactive(address);
		activeBytes += header.totalSize();
		if (shouldCompact()){
			try {
				compactData();
				newAddress = raf.length() - header.totalSize();
			} catch (IOException e) {
				System.out.println("AVISO: put teve sucesso, compactação falhou: " + e.getMessage());
			}
		}
		return newAddress;
	}


	@Override
	public String get(Long address) throws IOException {
		Header header = readHeader(address);
		if (header == null || !header.isActive()){
			return null;
		}
		byte[] bytes = readToByteArray(header);
		if (!isChecksumValid(bytes, header)){
			throw new IOException("Discrepância de checksum no endereço " + address);
		}
		return new String(bytes, StandardCharsets.UTF_8);
	}

	@Override
	public boolean delete(Long address) throws IOException {
		if(!markAsInactive(address)) {
			return false;
		}
		raf.getFD().sync();
		try {
			compactIfNeed();
		} catch (IOException e) {
			System.out.println("AVISO: delete teve sucesso, compactação falhou: " + e.getMessage());
		}
		return true;
	}

	@Override
	public Map<Long, Long> makeActiveRecords() throws IOException  {
		Map<Long, Long> map = makeAndValidateAddressMap();
		mapUpToDate = true;
		return map;
	}

	@Override
	public boolean getMapUpdateStatus() {
		return mapUpToDate;
	}

	@Override
	public int verify(List<Long> corrAddr) throws IOException {
		int[] corruptions = {0};
		long end = scan(header -> {
			if(!header.isActive()){
				return;
			}
			byte[] bytes = readToByteArray(header);
			if(!isChecksumValid(bytes, header)){
				corruptions[0]++;
				corrAddr.add(header.address());
			}
		});
		requireCleanEnd(end);
		return corruptions[0];
	}

	@Override
	public void close() throws IOException {
		raf.close();
	}

	//MÉTODOS INTERNOS

	private void compactData() throws IOException {
		File tempFile = new File(file.getParent(), TEMP_FILE_NAME);
		try (RandomAccessFile tempRAF = new RandomAccessFile(tempFile, "rw")) {
			tempRAF.setLength(0);
			long end = scan(header -> {
				if (header.isActive()){
					copyRecordToFile(header, tempRAF);
				}
			});
			requireCleanEnd(end);
			tempRAF.getFD().sync();
		}
		catch (IOException | RuntimeException e) {
			tempFile.delete(); throw e;
		}
		raf.close();
		try {
			Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		} finally {
			tempFile.delete();
			raf = new RandomAccessFile(file, "rw");
		}
		mapUpToDate = false;
		activeBytes = raf.length();
		inactiveBytes = 0;
	}

	private Map<Long, Long> makeAndValidateAddressMap() throws IOException {
		Map<Long, Long> map = new HashMap<>();
		List<Long> zombies = new LinkedList<>();
		scan(header -> {
			if(header.isActive()){
				Long zombieAddress = map.put(header.key(), header.address());
				if (zombieAddress != null){
					zombies.add(zombieAddress);
				}
			}
		});
		if (!zombies.isEmpty()){
			for(Long address : zombies){
				markAsInactive(address);
			}
			raf.getFD().sync();
		}
		return map;
	}

	//MÉTODOS AUXILIARES

	private long getChecksum(long key, byte[] value) {
		CRC32C crc = new CRC32C();
		crc.update(ByteBuffer.allocate(Long.BYTES + Integer.BYTES)
				.putLong(key).putInt(value.length).flip());
		crc.update(value, 0, value.length);
		return crc.getValue();
	}

	private boolean shouldCompact(){
		//quando 25% ou mais do arquivo for composto de registros marcados para remoção
		//e o tamanho do arquivo for maior que um tamanho minimo
		return inactiveBytes * 100  >= (activeBytes + inactiveBytes) * MAX_TOMBSTONE_PERCENT
				&& activeBytes + inactiveBytes > COMPACTION_SIZE_THRESHOLD;
	}

	private boolean markAsInactive(Long address) throws IOException {
		Header header = readHeader(address);
		if(header == null || !header.isActive()) {
			return false;
		}
		raf.seek(address + STATUS_OFFSET);
		raf.writeByte(INACTIVE_STATUS);
		inactiveBytes += header.totalSize();
		activeBytes -= header.totalSize();
		return true;
	}

	private Header readHeader(Long address) throws IOException{
		long fileSize = raf.length();
		if (address == null || address < 0 || address > fileSize - HEADER_SIZE){
			return null;
		}
		raf.seek(address);
		byte[] buffer = new byte[HEADER_SIZE];
		raf.readFully(buffer);
		ByteBuffer byteBuffer = ByteBuffer.wrap(buffer);
		byte[] syncMark = new byte[SYNC_MARKER_SIZE];
		byteBuffer.get(syncMark);
		int status = byteBuffer.get() & 0xFF;
		long key = byteBuffer.getLong();
		int valueSize = byteBuffer.getInt();
		long checksum = byteBuffer.getInt() & 0xFFFFFFFFL;
		if (valueSize < 0  || valueSize > MAX_VALUE_SIZE || address + HEADER_SIZE + valueSize > fileSize ||
				!Arrays.equals(syncMark, SYNC_MARKER) || !(isValidStatus(status))){
			return null;
		}
		return new Header(address, status, key, valueSize, checksum);
	}

	private long scan(RecordVisitor visitor) throws IOException{
		long address = 0L;
		Header header;
		while((header = readHeader(address)) != null) {
			visitor.visit(header);
			address = header.nextAddress();
		}
		return address;
	}

	private void copyRecordToFile(Header header, RandomAccessFile output) throws IOException {
		byte[] recordData = readToByteArray(header);
		if (!isChecksumValid(recordData, header)) {
			throw new IOException("Registro corrompido em " + header.address());
		}
		writeRecord(output, header, recordData);
	}

	private void writeRecord(RandomAccessFile output, Header header, byte[] recordData) throws IOException {
		ByteBuffer byteBuffer = ByteBuffer.allocate(header.totalSize());
		byteBuffer.put(SYNC_MARKER)
				.put((byte)header.status())
				.putLong(header.key())
				.putInt(header.valueSize())
				.putInt((int)header.checksum())
				.put(recordData);
		output.write(byteBuffer.array());

	}

	private boolean isChecksumValid(byte[] data, Header header){
		return getChecksum(header.key(), data) == header.checksum();
	}

	private long tailBytes(long end) throws IOException {
		return raf.length() - end;
	}

	private IOException corruptedTail(long end, long tail) {
		return new IOException("Arquivo corrompido a partir do byte " + end + ". "
				+ tail + " bytes afetados.");
	}

	private void requireCleanEnd(long end) throws IOException {
		long tail = tailBytes(end);
		if (tail != 0) throw corruptedTail(end, tail);
	}

	private byte[] readToByteArray(Header header) throws IOException {
		raf.seek(header.address() + HEADER_SIZE);
		byte[] bytes = new byte[header.valueSize()];
		raf.readFully(bytes);
		return bytes;
	}

	private void compactIfNeed() throws IOException {
		if (shouldCompact()){
			compactData();
		}
	}

	private boolean isValidStatus(int status){
		return status == INACTIVE_STATUS || status == ACTIVE_STATUS;
	}

}
